
package com.nexora.nexora.security;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.server.ResponseStatusException;

import java.net.IDN;
import java.net.Inet4Address;
import java.net.Inet6Address;
import java.net.InetAddress;
import java.net.URI;
import java.net.UnknownHostException;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;

@Component
public class DestinationValidator {

    private final Set<String> allowedOrigins;
    private final Set<String> allowedHosts;
    private final boolean allowHttp;

    /*
     * Conservative IPv4 special-purpose and non-public ranges.
     * CIDR notation is represented by address + prefix length.
     */
    private static final List<Cidr> RESTRICTED_IPV4 = List.of(
            cidr("0.0.0.0", 8),
            cidr("10.0.0.0", 8),
            cidr("100.64.0.0", 10),
            cidr("127.0.0.0", 8),
            cidr("169.254.0.0", 16),
            cidr("172.16.0.0", 12),
            cidr("192.0.0.0", 24),
            cidr("192.0.2.0", 24),
            cidr("192.88.99.0", 24),
            cidr("192.168.0.0", 16),
            cidr("198.18.0.0", 15),
            cidr("198.51.100.0", 24),
            cidr("203.0.113.0", 24),
            cidr("224.0.0.0", 4),
            cidr("240.0.0.0", 4)
    );

    /*
     * IPv6 policy:
     * - Only global-unicast 2000::/3 is considered.
     * - Known special-purpose, transition and documentation
     *   ranges inside that block are rejected.
     */
    private static final List<Cidr> RESTRICTED_IPV6 = List.of(
            cidr("2001::", 23),
            cidr("2001:db8::", 32),
            cidr("2002::", 16),
            cidr("3fff::", 20)
    );

    public DestinationValidator(
            @Value("${nexora.security.allowed-origins:}")
            String configuredAllowedOrigins,

            @Value("${nexora.security.allow-http:false}")
            boolean allowHttp
    ) {
        this.allowHttp = allowHttp;

        this.allowedOrigins = Arrays.stream(
                        configuredAllowedOrigins.split(",")
                )
                .map(String::trim)
                .filter(value -> !value.isBlank())
                .map(this::normalizeAllowedOrigin)
                .collect(Collectors.toUnmodifiableSet());

        this.allowedHosts = this.allowedOrigins.stream()
                .map(origin -> parseDestination(origin).host())
                .collect(Collectors.toUnmodifiableSet());
    }

    /*
     * Validate every address returned by DNS.
     *
     * A hostname is accepted only if ALL its resolved addresses
     * satisfy the destination policy.
     */
    public void validateResolvedAddresses(
            String host,
            InetAddress[] addresses
    ) throws UnknownHostException {

        if (host == null || host.isBlank()
                || addresses == null || addresses.length == 0) {
            throw new UnknownHostException(
                    "Destination hostname did not resolve."
            );
        }

        String normalizedHost;

        try {
            normalizedHost = normalizeHost(host);
        } catch (Exception ex) {
            throw new UnknownHostException(
                    "Invalid destination hostname."
            );
        }

        boolean explicitlyAllowedHost =
                allowedHosts.contains(normalizedHost);

        for (InetAddress address : addresses) {

            if (address == null) {
                throw new UnknownHostException(
                        "DNS returned an invalid address."
                );
            }

            /*
             * Explicitly allowed development hosts must resolve
             * exclusively to loopback addresses.
             */
            if (explicitlyAllowedHost) {

                if (!address.isLoopbackAddress()) {
                    throw new UnknownHostException(
                            "Allowlisted development hostname resolved " +
                                    "to a non-loopback address."
                    );
                }

                continue;
            }

            if (isRestrictedAddress(address)) {
                throw new UnknownHostException(
                        "Destination resolves to a restricted IP address."
                );
            }
        }
    }

    /*
     * Validate an outbound URL before it is used.
     */
    public void validate(String rawUrl) {

        try {
            if (rawUrl == null || rawUrl.isBlank()) {
                reject("Destination URL is required.");
            }

            Destination destination = parseDestination(rawUrl);

            String scheme = destination.scheme();

            if (!scheme.equals("https")
                    && !(allowHttp && scheme.equals("http"))) {
                reject("Only permitted HTTP/HTTPS destinations are allowed.");
            }

            String origin = buildOrigin(
                    scheme,
                    destination.host(),
                    destination.port()
            );

            /*
             * An explicitly configured origin can use private
             * addresses, but its DNS resolution is still restricted
             * to loopback by ValidatingDnsResolver.
             */
            if (allowedOrigins.contains(origin)) {
                return;
            }

            InetAddress[] addresses;

            if (isIpv6Literal(destination.host())) {
                addresses = new InetAddress[]{
                        InetAddress.getByName(destination.host())
                };
            } else {
                addresses = InetAddress.getAllByName(
                        destination.host()
                );
            }

            if (addresses.length == 0) {
                reject("Destination hostname did not resolve.");
            }

            for (InetAddress address : addresses) {
                if (isRestrictedAddress(address)) {
                    reject(
                            "Destination resolves to a restricted IP address."
                    );
                }
            }

        } catch (ResponseStatusException ex) {
            throw ex;

        } catch (UnknownHostException ex) {
            reject("Destination hostname could not be resolved.");

        } catch (Exception ex) {
            reject("Invalid or unsafe destination URL.");
        }
    }

    /*
     * Returns true when an address is not permitted as a
     * public outbound destination.
     */
    public boolean isRestrictedAddress(InetAddress address) {

        if (address == null) {
            return true;
        }

        if (address.isAnyLocalAddress()
                || address.isLoopbackAddress()
                || address.isLinkLocalAddress()
                || address.isSiteLocalAddress()
                || address.isMulticastAddress()) {
            return true;
        }

        byte[] bytes = address.getAddress();

        if (address instanceof Inet4Address) {
            return matchesAny(bytes, RESTRICTED_IPV4);
        }

        if (address instanceof Inet6Address) {

            /*
             * IPv4-mapped IPv6 addresses must receive the same
             * treatment as their embedded IPv4 addresses.
             */
            if (isIpv4MappedIpv6(bytes)) {
                byte[] ipv4 = Arrays.copyOfRange(bytes, 12, 16);

                try {
                    return matchesAny(
                            ipv4,
                            RESTRICTED_IPV4
                    );
                } catch (Exception ex) {
                    return true;
                }
            }

            /*
             * Permit only global-unicast IPv6: 2000::/3.
             * This excludes unique-local, link-local,
             * multicast, unspecified and other non-global ranges.
             */
            if (!matches(bytes, cidr("2000::", 3))) {
                return true;
            }

            return matchesAny(bytes, RESTRICTED_IPV6);
        }

        // Unknown address representation: fail closed.
        return true;
    }

    private boolean isIpv4MappedIpv6(byte[] bytes) {

        if (bytes == null || bytes.length != 16) {
            return false;
        }

        for (int i = 0; i < 10; i++) {
            if (bytes[i] != 0) {
                return false;
            }
        }

        return bytes[10] == (byte) 0xFF
                && bytes[11] == (byte) 0xFF;
    }

    private boolean matchesAny(
            byte[] address,
            List<Cidr> ranges
    ) {
        return ranges.stream()
                .anyMatch(range -> matches(address, range));
    }

    private boolean matches(
            byte[] address,
            Cidr cidr
    ) {

        if (address.length != cidr.network().length) {
            return false;
        }

        int fullBytes = cidr.prefixLength() / 8;
        int remainingBits = cidr.prefixLength() % 8;

        for (int i = 0; i < fullBytes; i++) {
            if (address[i] != cidr.network()[i]) {
                return false;
            }
        }

        if (remainingBits == 0) {
            return true;
        }

        int mask = (0xFF << (8 - remainingBits)) & 0xFF;

        return ((address[fullBytes] & 0xFF) & mask)
                == ((cidr.network()[fullBytes] & 0xFF) & mask);
    }

    private static Cidr cidr(
            String network,
            int prefixLength
    ) {
        try {
            InetAddress address = InetAddress.getByName(network);

            return new Cidr(
                    address.getAddress(),
                    prefixLength
            );

        } catch (UnknownHostException ex) {
            throw new IllegalStateException(
                    "Invalid internal CIDR: " + network,
                    ex
            );
        }
    }

    /*
     * Strictly validate configured origins.
     * Paths, queries, fragments and credentials are not allowed.
     */
    private String normalizeAllowedOrigin(String rawOrigin) {

        try {
            Destination destination = parseDestination(rawOrigin);

            if (!destination.path().isEmpty()
                    && !destination.path().equals("/")) {
                throw new IllegalArgumentException(
                        "Allowed origins cannot contain a path."
                );
            }

            if (destination.query() != null) {
                throw new IllegalArgumentException(
                        "Allowed origins cannot contain a query."
                );
            }

            if (destination.fragment() != null) {
                throw new IllegalArgumentException(
                        "Allowed origins cannot contain a fragment."
                );
            }

            if (!destination.scheme().equals("https")
                    && !(allowHttp
                    && destination.scheme().equals("http"))) {
                throw new IllegalArgumentException(
                        "Invalid allowed-origin scheme."
                );
            }

            return buildOrigin(
                    destination.scheme(),
                    destination.host(),
                    destination.port()
            );

        } catch (Exception ex) {
            throw new IllegalArgumentException(
                    "Invalid allowed origin: " + rawOrigin,
                    ex
            );
        }
    }

    /*
     * Parse and normalize a URL without performing DNS resolution.
     */
    private Destination parseDestination(String rawUrl) {

        try {
            URI uri = URI.create(rawUrl).normalize();

            if (uri.isOpaque()
                    || uri.getScheme() == null
                    || uri.getRawUserInfo() != null
                    || uri.getRawFragment() != null) {
                throw new IllegalArgumentException(
                        "Invalid destination URL."
                );
            }

            String scheme = uri.getScheme()
                    .toLowerCase(Locale.ROOT);

            String authority = uri.getRawAuthority();

            if (authority == null || authority.isBlank()) {
                throw new IllegalArgumentException(
                        "Destination host is required."
                );
            }

            Authority parsedAuthority = parseAuthority(authority);

            String host = normalizeHost(parsedAuthority.host());

            int port = parsedAuthority.port();

            if (port == 0 || port < -1 || port > 65535) {
                throw new IllegalArgumentException(
                        "Invalid destination port."
                );
            }

            if (parsedAuthority.explicitPort() && port == -1) {
                throw new IllegalArgumentException(
                        "Invalid destination port."
                );
            }

            return new Destination(
                    scheme,
                    host,
                    port,
                    uri.getRawPath() == null ? "" : uri.getRawPath(),
                    uri.getRawQuery(),
                    uri.getRawFragment()
            );

        } catch (Exception ex) {
            if (ex instanceof IllegalArgumentException illegal) {
                throw illegal;
            }

            throw new IllegalArgumentException(
                    "Invalid destination URL.",
                    ex
            );
        }
    }

    /*
     * Parse authority manually so Unicode domain names and
     * bracketed IPv6 literals can be handled consistently.
     */
    private Authority parseAuthority(String authority) {

        if (authority.contains("@")) {
            throw new IllegalArgumentException(
                    "URL credentials are not allowed."
            );
        }

        if (authority.startsWith("[")) {

            int closingBracket = authority.indexOf(']');

            if (closingBracket < 0) {
                throw new IllegalArgumentException(
                        "Invalid IPv6 destination."
                );
            }

            String host = authority.substring(
                    1,
                    closingBracket
            );

            String remaining = authority.substring(
                    closingBracket + 1
            );

            if (!remaining.isEmpty() && !remaining.startsWith(":")) {
                throw new IllegalArgumentException(
                        "Invalid IPv6 authority."
                );
            }

            boolean explicitPort = !remaining.isEmpty();

            int port = explicitPort
                    ? parsePort(remaining.substring(1))
                    : -1;

            if (!isIpv6Literal(host)) {
                throw new IllegalArgumentException(
                        "Invalid IPv6 literal."
                );
            }

            return new Authority(host, port, explicitPort);
        }

        if (authority.contains("[") || authority.contains("]")) {
            throw new IllegalArgumentException(
                    "Invalid destination authority."
            );
        }

        long colonCount = authority.chars()
                .filter(ch -> ch == ':')
                .count();

        if (colonCount > 1) {
            throw new IllegalArgumentException(
                    "IPv6 addresses must use brackets."
            );
        }

        if (colonCount == 1) {

            int separator = authority.lastIndexOf(':');

            String host = authority.substring(0, separator);
            String portText = authority.substring(separator + 1);

            if (host.isBlank()) {
                throw new IllegalArgumentException(
                        "Destination host is required."
                );
            }

            return new Authority(
                    host,
                    parsePort(portText),
                    true
            );
        }

        return new Authority(authority, -1, false);
    }

    private int parsePort(String portText) {

        if (portText == null
                || portText.isBlank()
                || !portText.chars().allMatch(Character::isDigit)) {
            throw new IllegalArgumentException(
                    "Invalid destination port."
            );
        }

        try {
            return Integer.parseInt(portText);
        } catch (NumberFormatException ex) {
            throw new IllegalArgumentException(
                    "Invalid destination port.",
                    ex
            );
        }
    }

    /*
     * Normalize DNS names using IDN and IPv6 literals using
     * their canonical address representation.
     */
    private String normalizeHost(String rawHost) {

        if (rawHost == null || rawHost.isBlank()) {
            throw new IllegalArgumentException(
                    "Destination host is required."
            );
        }

        String host = rawHost.trim();

        if (host.startsWith("[") && host.endsWith("]")) {
            host = host.substring(1, host.length() - 1);
        }

        if (host.endsWith(".")) {
            throw new IllegalArgumentException(
                    "Trailing-dot hostnames are not allowed."
            );
        }

        if (isIpv6Literal(host)) {

            try {
                InetAddress address = InetAddress.getByName(host);

                if (!(address instanceof Inet6Address)) {
                    throw new IllegalArgumentException(
                            "Invalid IPv6 literal."
                    );
                }

                return address.getHostAddress()
                        .toLowerCase(Locale.ROOT)
                        .split("%")[0];

            } catch (UnknownHostException ex) {
                throw new IllegalArgumentException(
                        "Invalid IPv6 literal.",
                        ex
                );
            }
        }

        if (host.contains(":")
                || host.contains("%")
                || host.contains("/")
                || host.contains("\\")
                || host.contains("@")) {
            throw new IllegalArgumentException(
                    "Invalid destination hostname."
            );
        }

        String normalized = IDN.toASCII(
                host,
                IDN.USE_STD3_ASCII_RULES
        ).toLowerCase(Locale.ROOT);

        if (normalized.isBlank() || normalized.length() > 253) {
            throw new IllegalArgumentException(
                    "Invalid destination hostname."
            );
        }

        return normalized;
    }

    private boolean isIpv6Literal(String host) {
        return host != null && host.contains(":");
    }

    private String buildOrigin(
            String scheme,
            String host,
            int port
    ) {

        int effectivePort = port;

        if (effectivePort == -1) {
            effectivePort = scheme.equals("https") ? 443 : 80;
        }

        String formattedHost = isIpv6Literal(host)
                ? "[" + host + "]"
                : host;

        return scheme.toLowerCase(Locale.ROOT)
                + "://"
                + formattedHost
                + ":"
                + effectivePort;
    }

    private void reject(String message) {
        throw new ResponseStatusException(
                HttpStatus.FORBIDDEN,
                message
        );
    }

    private record Cidr(
            byte[] network,
            int prefixLength
    ) {
    }

    private record Authority(
            String host,
            int port,
            boolean explicitPort
    ) {
    }

    private record Destination(
            String scheme,
            String host,
            int port,
            String path,
            String query,
            String fragment
    ) {
    }
}
