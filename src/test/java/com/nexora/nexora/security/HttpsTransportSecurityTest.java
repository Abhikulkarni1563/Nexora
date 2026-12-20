
package com.nexora.nexora.security;

import com.nexora.nexora.config.RestClientConfig;
import com.sun.net.httpserver.HttpsConfigurator;
import com.sun.net.httpserver.HttpsServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;

import javax.net.ssl.KeyManagerFactory;
import javax.net.ssl.SSLContext;
import javax.net.ssl.TrustManagerFactory;

import java.io.InputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.*;

class HttpsTransportSecurityTest {

    private HttpsServer server;
    private int port;

    private String validUrl;
    private String wrongHostUrl;

    private SSLContext serverSslContext;
    private SSLContext trustedClientContext;

    @BeforeEach
    void setUp() throws Exception {

        serverSslContext = loadServerContext();
        trustedClientContext = loadTrustedClientContext();

        server = HttpsServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        port = server.getAddress().getPort();

        validUrl = "https://nexora.test:" + port;
        wrongHostUrl = "https://wrong.test:" + port;

        server.setHttpsConfigurator(
                new HttpsConfigurator(serverSslContext)
        );

        server.createContext("/", exchange -> {

            byte[] body = "secure-transport-ok".getBytes(
                    StandardCharsets.UTF_8
            );

            exchange.getResponseHeaders().add(
                    "Content-Type",
                    "text/plain"
            );

            exchange.sendResponseHeaders(200, body.length);

            try (var output = exchange.getResponseBody()) {
                output.write(body);
            }
        });

        server.start();
    }

    @AfterEach
    void tearDown() {

        if (server != null) {
            server.stop(0);
        }
    }

    private SSLContext loadServerContext() throws Exception {

        KeyStore keyStore = KeyStore.getInstance("PKCS12");

        try (InputStream input = resource("server.p12")) {
            keyStore.load(input, "changeit".toCharArray());
        }

        KeyManagerFactory keyManagerFactory =
                KeyManagerFactory.getInstance(
                        KeyManagerFactory.getDefaultAlgorithm()
                );

        keyManagerFactory.init(
                keyStore,
                "changeit".toCharArray()
        );

        SSLContext context = SSLContext.getInstance("TLS");

        context.init(
                keyManagerFactory.getKeyManagers(),
                null,
                null
        );

        return context;
    }

    private SSLContext loadTrustedClientContext() throws Exception {

        KeyStore trustStore = KeyStore.getInstance("PKCS12");

        try (InputStream input = resource("truststore.p12")) {
            trustStore.load(input, "changeit".toCharArray());
        }

        TrustManagerFactory trustManagerFactory =
                TrustManagerFactory.getInstance(
                        TrustManagerFactory.getDefaultAlgorithm()
                );

        trustManagerFactory.init(trustStore);

        SSLContext context = SSLContext.getInstance("TLS");

        context.init(
                null,
                trustManagerFactory.getTrustManagers(),
                null
        );

        return context;
    }

    private InputStream resource(String filename) {

        InputStream input = getClass().getResourceAsStream(
                "/tls/" + filename
        );

        if (input == null) {
            throw new IllegalStateException(
                    "Missing TLS test resource: " + filename
            );
        }

        return input;
    }

    private RestClient createClient(
            String allowedOrigins,
            SSLContext clientContext,
            AtomicInteger dnsCalls
    ) {

        DestinationValidator validator =
                new DestinationValidator(
                        allowedOrigins,
                        false
                );

        DnsLookup lookup = hostname -> {

            dnsCalls.incrementAndGet();

            if (!hostname.equals("nexora.test")
                    && !hostname.equals("wrong.test")) {

                throw new UnknownHostException(hostname);
            }

            return new InetAddress[]{
                    InetAddress.getByAddress(
                            new byte[]{127, 0, 0, 1}
                    )
            };
        };

        ValidatingDnsResolver resolver =
                new ValidatingDnsResolver(lookup, validator);

        RestClientConfig config = new RestClientConfig();

        return config.createRestClient(
                resolver,
                validator,
                Duration.ofSeconds(3),
                Duration.ofSeconds(5),
                clientContext
        );
    }

    @Test
    void shouldAcceptTrustedCertificateWithMatchingHostname() {

        AtomicInteger dnsCalls = new AtomicInteger();

        RestClient client = createClient(
                validUrl,
                trustedClientContext,
                dnsCalls
        );

        String response = client.get()
                .uri(validUrl + "/")
                .retrieve()
                .body(String.class);

        assertEquals("secure-transport-ok", response);
        assertEquals(1, dnsCalls.get());
    }

    @Test
    void shouldRejectTrustedCertificateWithMismatchedHostname() {

        AtomicInteger dnsCalls = new AtomicInteger();

        RestClient client = createClient(
                validUrl + "," + wrongHostUrl,
                trustedClientContext,
                dnsCalls
        );

        assertThrows(
                ResourceAccessException.class,
                () -> client.get()
                        .uri(wrongHostUrl + "/")
                        .retrieve()
                        .body(String.class)
        );

        assertEquals(1, dnsCalls.get());
    }

    @Test
    void shouldRejectUntrustedCertificate() throws Exception {

        AtomicInteger dnsCalls = new AtomicInteger();

        SSLContext untrustedContext = SSLContext.getDefault();

        RestClient client = createClient(
                validUrl,
                untrustedContext,
                dnsCalls
        );

        assertThrows(
                ResourceAccessException.class,
                () -> client.get()
                        .uri(validUrl + "/")
                        .retrieve()
                        .body(String.class)
        );

        assertEquals(1, dnsCalls.get());
    }
}
