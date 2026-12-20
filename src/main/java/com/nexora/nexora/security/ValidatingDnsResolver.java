
package com.nexora.nexora.security;

import lombok.RequiredArgsConstructor;
import org.apache.hc.client5.http.DnsResolver;
import org.springframework.stereotype.Component;

import java.net.InetAddress;
import java.net.UnknownHostException;

@Component
@RequiredArgsConstructor
public class ValidatingDnsResolver implements DnsResolver {

    private final DnsLookup dnsLookup;
    private final DestinationValidator destinationValidator;

    @Override
    public InetAddress[] resolve(String host)
            throws UnknownHostException {

        // 1. Resolve all addresses through the injected DNS provider.
        InetAddress[] addresses = dnsLookup.resolve(host);

        // 2. Validate every returned address.
        destinationValidator.validateResolvedAddresses(
                host,
                addresses
        );

        // 3. Apache receives only validated addresses.
        return addresses;
    }

    @Override
    public String resolveCanonicalHostname(String host) {

        // Avoid an additional DNS lookup.
        return host;
    }
}
