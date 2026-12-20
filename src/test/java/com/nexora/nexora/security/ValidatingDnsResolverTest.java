
package com.nexora.nexora.security;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.InetAddress;
import java.net.UnknownHostException;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class ValidatingDnsResolverTest {

    private DestinationValidator validator;

    @BeforeEach
    void setUp() {

        validator = new DestinationValidator(
                "http://localhost:8081",
                true
        );
    }

    @Test
    void shouldResolveAndAllowPublicAddress() throws Exception {

        DnsLookup lookup = hostname -> new InetAddress[]{
                ip("8.8.8.8")
        };

        ValidatingDnsResolver resolver =
                new ValidatingDnsResolver(lookup, validator);

        InetAddress[] result = resolver.resolve("example.com");

        assertEquals(1, result.length);
        assertEquals("8.8.8.8", result[0].getHostAddress());
    }

    @Test
    void shouldRejectPrivateAddress() {

        DnsLookup lookup = hostname -> new InetAddress[]{
                ip("192.168.1.10")
        };

        ValidatingDnsResolver resolver =
                new ValidatingDnsResolver(lookup, validator);

        assertThrows(
                UnknownHostException.class,
                () -> resolver.resolve("example.com")
        );
    }

    @Test
    void shouldRejectMixedPublicAndPrivateAddresses() {

        DnsLookup lookup = hostname -> new InetAddress[]{
                ip("8.8.8.8"),
                ip("192.168.1.10")
        };

        ValidatingDnsResolver resolver =
                new ValidatingDnsResolver(lookup, validator);

        assertThrows(
                UnknownHostException.class,
                () -> resolver.resolve("example.com")
        );
    }

    @Test
    void shouldAllowConfiguredLocalhostLoopback() throws Exception {

        DnsLookup lookup = hostname -> new InetAddress[]{
                ip("127.0.0.1")
        };

        ValidatingDnsResolver resolver =
                new ValidatingDnsResolver(lookup, validator);

        InetAddress[] result = resolver.resolve("localhost");

        assertEquals(1, result.length);
        assertTrue(result[0].isLoopbackAddress());
    }

    @Test
    void shouldRejectLocalhostResolvingToPrivateAddress() {

        DnsLookup lookup = hostname -> new InetAddress[]{
                ip("192.168.1.10")
        };

        ValidatingDnsResolver resolver =
                new ValidatingDnsResolver(lookup, validator);

        assertThrows(
                UnknownHostException.class,
                () -> resolver.resolve("localhost")
        );
    }

    @Test
    void shouldRejectDnsRebindingOnSecondResolution() throws Exception {

        AtomicInteger lookupCount = new AtomicInteger();

        DnsLookup lookup = hostname -> {

            int count = lookupCount.incrementAndGet();

            if (count == 1) {
                return new InetAddress[]{
                        ip("8.8.8.8")
                };
            }

            return new InetAddress[]{
                    ip("127.0.0.1")
            };
        };

        ValidatingDnsResolver resolver =
                new ValidatingDnsResolver(lookup, validator);

        // First DNS lookup: public address.
        InetAddress[] firstResult =
                resolver.resolve("attacker.example");

        assertEquals("8.8.8.8",
                firstResult[0].getHostAddress());

        // Second DNS lookup: loopback address.
        assertThrows(
                UnknownHostException.class,
                () -> resolver.resolve("attacker.example")
        );

        assertEquals(2, lookupCount.get());
    }

    @Test
    void shouldRejectEmptyDnsResults() {

        DnsLookup lookup = hostname -> new InetAddress[0];

        ValidatingDnsResolver resolver =
                new ValidatingDnsResolver(lookup, validator);

        assertThrows(
                UnknownHostException.class,
                () -> resolver.resolve("example.com")
        );
    }

    @Test
    void shouldNotPerformAdditionalDnsLookupForCanonicalHostname() {

        AtomicInteger lookupCount = new AtomicInteger();

        DnsLookup lookup = hostname -> {
            lookupCount.incrementAndGet();
            return new InetAddress[]{ip("8.8.8.8")};
        };

        ValidatingDnsResolver resolver =
                new ValidatingDnsResolver(lookup, validator);

        assertEquals(
                "example.com",
                resolver.resolveCanonicalHostname("example.com")
        );

        assertEquals(0, lookupCount.get());
    }

    private InetAddress ip(String address) {

        try {
            return InetAddress.getByName(address);
        } catch (UnknownHostException ex) {
            throw new IllegalArgumentException(
                    "Invalid test IP address: " + address,
                    ex
            );
        }
    }
}
