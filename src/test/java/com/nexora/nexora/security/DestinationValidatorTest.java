
package com.nexora.nexora.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.net.InetAddress;
import java.net.UnknownHostException;

import static org.junit.jupiter.api.Assertions.*;

class DestinationValidatorTest {

    private DestinationValidator validator;

    @BeforeEach
    void setUp() {
        validator = new DestinationValidator(
                "http://localhost:8081,http://127.0.0.1:8099",
                true
        );
    }

    // --------------------------------------------------
    // Existing tests
    // --------------------------------------------------

    @Test
    void shouldAllowLocalhostIpv4Loopback() throws Exception {
        assertDoesNotThrow(() ->
                validator.validateResolvedAddresses(
                        "localhost",
                        new InetAddress[]{ip("127.0.0.1")}
                )
        );
    }

    @Test
    void shouldAllowLocalhostIpv6Loopback() throws Exception {
        assertDoesNotThrow(() ->
                validator.validateResolvedAddresses(
                        "localhost",
                        new InetAddress[]{ip("::1")}
                )
        );
    }

    @Test
    void shouldRejectLocalhostPrivateAddress() throws Exception {
        assertThrows(
                UnknownHostException.class,
                () -> validator.validateResolvedAddresses(
                        "localhost",
                        new InetAddress[]{ip("192.168.1.10")}
                )
        );
    }

    @Test
    void shouldRejectLocalhostMixedAddresses() throws Exception {
        assertThrows(
                UnknownHostException.class,
                () -> validator.validateResolvedAddresses(
                        "localhost",
                        new InetAddress[]{
                                ip("127.0.0.1"),
                                ip("192.168.1.10")
                        }
                )
        );
    }

    @Test
    void shouldAllowPublicHostnamePublicAddress() throws Exception {
        assertDoesNotThrow(() ->
                validator.validateResolvedAddresses(
                        "example.com",
                        new InetAddress[]{ip("8.8.8.8")}
                )
        );
    }

    @Test
    void shouldRejectPublicHostnameMixedAddresses() throws Exception {
        assertThrows(
                UnknownHostException.class,
                () -> validator.validateResolvedAddresses(
                        "example.com",
                        new InetAddress[]{
                                ip("8.8.8.8"),
                                ip("192.168.1.10")
                        }
                )
        );
    }

    @Test
    void shouldRejectPublicHostnameLoopbackAddress() throws Exception {
        assertThrows(
                UnknownHostException.class,
                () -> validator.validateResolvedAddresses(
                        "example.com",
                        new InetAddress[]{ip("127.0.0.1")}
                )
        );
    }

    @Test
    void shouldRejectEmptyDnsResults() {
        assertThrows(
                UnknownHostException.class,
                () -> validator.validateResolvedAddresses(
                        "example.com",
                        new InetAddress[0]
                )
        );
    }

    // --------------------------------------------------
    // IPv4 special-purpose address tests
    // --------------------------------------------------

    @Test
    void shouldRejectCarrierGradeNatAddress() throws Exception {
        assertRestricted("100.64.0.1");
    }

    @Test
    void shouldRejectBenchmarkingAddress() throws Exception {
        assertRestricted("198.18.0.1");
    }

    @Test
    void shouldRejectDocumentationAddress() throws Exception {
        assertRestricted("192.0.2.10");
        assertRestricted("198.51.100.10");
        assertRestricted("203.0.113.10");
    }

    @Test
    void shouldRejectSixToFourRelayAnycastAddress() throws Exception {
        assertRestricted("192.88.99.1");
    }

    @Test
    void shouldRejectReservedIpv4Address() throws Exception {
        assertRestricted("240.0.0.1");
    }

    @Test
    void shouldRejectMulticastIpv4Address() throws Exception {
        assertRestricted("224.0.0.1");
    }

    // --------------------------------------------------
    // IPv6 tests
    // --------------------------------------------------

    @Test
    void shouldAllowPublicIpv6Address() throws Exception {
        assertFalse(
                validator.isRestrictedAddress(
                        ip("2606:4700:4700::1111")
                )
        );
    }

    @Test
    void shouldRejectIpv6UniqueLocalAddress() throws Exception {
        assertRestricted("fc00::1");
    }

    @Test
    void shouldRejectIpv6LinkLocalAddress() throws Exception {
        assertRestricted("fe80::1");
    }

    @Test
    void shouldRejectIpv6DocumentationAddress() throws Exception {
        assertRestricted("2001:db8::1");
    }

    @Test
    void shouldRejectIpv6TransitionAddresses() throws Exception {
        assertRestricted("2002::1");
        assertRestricted("2001::1");
    }

    @Test
    void shouldRejectIpv6DocumentationBlock() throws Exception {
        assertRestricted("3fff::1");
    }

    @Test
    void shouldRejectIpv4MappedIpv6PrivateAddress() throws Exception {
        byte[] mapped = new byte[16];

        mapped[10] = (byte) 0xFF;
        mapped[11] = (byte) 0xFF;
        mapped[12] = (byte) 192;
        mapped[13] = (byte) 168;
        mapped[14] = 1;
        mapped[15] = 10;

        InetAddress address = InetAddress.getByAddress(mapped);

        assertTrue(validator.isRestrictedAddress(address));
    }

    // --------------------------------------------------
    // Allowed-origin tests
    // --------------------------------------------------

    @Test
    void shouldAllowConfiguredLocalhostOrigin() {
        assertDoesNotThrow(() ->
                validator.validate("http://localhost:8081/api/test")
        );
    }

    @Test
    void shouldRejectUnconfiguredLocalhostOrigin() {
        assertThrows(
                ResponseStatusException.class,
                () -> validator.validate("http://localhost:8082/api/test")
        );
    }

    @Test
    void shouldAllowConfiguredIpv6LoopbackOrigin() {
        DestinationValidator ipv6Validator =
                new DestinationValidator(
                        "http://[::1]:8090",
                        true
                );

        assertDoesNotThrow(() ->
                ipv6Validator.validate("http://[::1]:8090/api/test")
        );
    }

    @Test
    void shouldNormalizeDefaultHttpsPort() {
        DestinationValidator httpsValidator =
                new DestinationValidator(
                        "https://example.com",
                        false
                );

        assertDoesNotThrow(() ->
                httpsValidator.validate("https://example.com:443/api")
        );
    }

    @Test
    void shouldNormalizeInternationalDomainNames() {
        DestinationValidator idnValidator =
                new DestinationValidator(
                        "https://xn--bcher-kva.example",
                        false
                );

        assertDoesNotThrow(() ->
                idnValidator.validate("https://bücher.example/api")
        );
    }

    @Test
    void shouldRejectAllowedOriginWithPath() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new DestinationValidator(
                        "http://localhost:8081/unexpected",
                        true
                )
        );
    }

    @Test
    void shouldRejectAllowedOriginWithQuery() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new DestinationValidator(
                        "http://localhost:8081?admin=true",
                        true
                )
        );
    }

    @Test
    void shouldRejectAllowedOriginWithFragment() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new DestinationValidator(
                        "http://localhost:8081#fragment",
                        true
                )
        );
    }

    @Test
    void shouldRejectAllowedOriginWithCredentials() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new DestinationValidator(
                        "http://user:password@localhost:8081",
                        true
                )
        );
    }

    @Test
    void shouldRejectHttpAllowedOriginWhenHttpIsDisabled() {
        assertThrows(
                IllegalArgumentException.class,
                () -> new DestinationValidator(
                        "http://localhost:8081",
                        false
                )
        );
    }

    // --------------------------------------------------
    // General URL validation tests
    // --------------------------------------------------

    @Test
    void shouldRejectUrlWithCredentials() {
        assertThrows(
                ResponseStatusException.class,
                () -> validator.validate(
                        "http://user:password@localhost:8081"
                )
        );
    }

    @Test
    void shouldRejectUrlWithFragment() {
        assertThrows(
                ResponseStatusException.class,
                () -> validator.validate(
                        "http://localhost:8081/api#fragment"
                )
        );
    }

    @Test
    void shouldRejectHttpsWhenHttpIsDisabled() {
        DestinationValidator httpsOnly =
                new DestinationValidator("", false);

        assertThrows(
                ResponseStatusException.class,
                () -> httpsOnly.validate("http://example.com")
        );
    }

    @Test
    void shouldRejectInvalidPort() {
        assertThrows(
                ResponseStatusException.class,
                () -> validator.validate("http://localhost:70000")
        );
    }

    @Test
    void shouldRejectPortZero() {
        assertThrows(
                ResponseStatusException.class,
                () -> validator.validate("http://localhost:0")
        );
    }

    @Test
    void shouldRejectTrailingDotHostname() {
        assertThrows(
                ResponseStatusException.class,
                () -> validator.validate("https://example.com.")
        );
    }

    @Test
    void shouldRejectUnbracketedIpv6Url() {
        assertThrows(
                ResponseStatusException.class,
                () -> validator.validate("http://2001:4860:4860::8888")
        );
    }

    // --------------------------------------------------
    // Helpers
    // --------------------------------------------------

    private void assertRestricted(String address)
            throws UnknownHostException {

        assertTrue(
                validator.isRestrictedAddress(ip(address)),
                "Expected restricted address: " + address
        );
    }

    private InetAddress ip(String address)
            throws UnknownHostException {

        return InetAddress.getByName(address);
    }
}
