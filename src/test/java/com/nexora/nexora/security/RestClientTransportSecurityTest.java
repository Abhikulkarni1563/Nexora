
package com.nexora.nexora.security;

import com.nexora.nexora.config.RestClientConfig;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.UnknownHostException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class RestClientTransportSecurityTest {

    private HttpServer server;
    private int port;

    private final AtomicInteger requestCount = new AtomicInteger();
    private final AtomicInteger redirectTargetCount = new AtomicInteger();
    private final AtomicReference<String> receivedHost = new AtomicReference<>();

    private String baseUrl;
    private DestinationValidator validator;

    @BeforeEach
    void setUp() throws IOException {

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0),
                0
        );

        port = server.getAddress().getPort();

        baseUrl = "http://nexora.test:" + port;

        server.createContext("/", this::handleRequest);

        server.start();

        validator = new DestinationValidator(
                baseUrl,
                true
        );
    }

    @AfterEach
    void tearDown() {

        if (server != null) {
            server.stop(0);
        }
    }

    private void handleRequest(HttpExchange exchange)
            throws IOException {

        requestCount.incrementAndGet();

        receivedHost.set(
                exchange.getRequestHeaders().getFirst("Host")
        );

        String path = exchange.getRequestURI().getPath();

        if (path.equals("/redirect")) {

            exchange.getResponseHeaders().add(
                    "Location",
                    baseUrl + "/redirect-target"
            );

            exchange.sendResponseHeaders(302, -1);
            exchange.close();
            return;
        }

        if (path.equals("/redirect-target")) {
            redirectTargetCount.incrementAndGet();
        }

        if (path.equals("/close")) {
            exchange.getResponseHeaders().add(
                    "Connection",
                    "close"
            );
        }

        byte[] body = "transport-ok".getBytes(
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
    }

    private RestClient createClient(DnsLookup lookup) {

        ValidatingDnsResolver resolver =
                new ValidatingDnsResolver(
                        lookup,
                        validator
                );

        RestClientConfig config = new RestClientConfig();

        return config.restClient(
                resolver,
                validator,
                Duration.ofSeconds(3),
                Duration.ofSeconds(5)
        );
    }

    private InetAddress ip(String address) {

        try {
            return InetAddress.getByAddress(
                    new byte[]{
                            (byte) Integer.parseInt(address.split("\\.")[0]),
                            (byte) Integer.parseInt(address.split("\\.")[1]),
                            (byte) Integer.parseInt(address.split("\\.")[2]),
                            (byte) Integer.parseInt(address.split("\\.")[3])
                    }
            );
        } catch (Exception ex) {
            throw new IllegalArgumentException(ex);
        }
    }

    @Test
    void shouldConnectToValidatedDnsAddress() {

        AtomicInteger dnsCalls = new AtomicInteger();

        DnsLookup lookup = hostname -> {

            assertEquals("nexora.test", hostname);

            dnsCalls.incrementAndGet();

            return new InetAddress[]{
                    ip("127.0.0.1")
            };
        };

        RestClient client = createClient(lookup);

        String response = client.get()
                .uri(baseUrl + "/")
                .retrieve()
                .body(String.class);

        assertEquals("transport-ok", response);
        assertEquals(1, requestCount.get());
        assertEquals(1, dnsCalls.get());
    }

    @Test
    void shouldPreserveHttpHostHeaderWhenConnectingToResolvedIp() {

        DnsLookup lookup = hostname -> new InetAddress[]{
                ip("127.0.0.1")
        };

        RestClient client = createClient(lookup);

        client.get()
                .uri(baseUrl + "/")
                .retrieve()
                .body(String.class);

        assertNotNull(receivedHost.get());

        assertEquals(
                "nexora.test:" + port,
                receivedHost.get()
        );
    }

    @Test
    void shouldRejectRebindingOnNewConnection() {

        AtomicInteger dnsCalls = new AtomicInteger();

        DnsLookup lookup = hostname -> {

            int call = dnsCalls.incrementAndGet();

            if (call == 1) {
                return new InetAddress[]{
                        ip("127.0.0.1")
                };
            }

            return new InetAddress[]{
                    ip("192.168.1.10")
            };
        };

        RestClient client = createClient(lookup);

        // First request establishes a valid connection.
        String firstResponse = client.get()
                .uri(baseUrl + "/close")
                .retrieve()
                .body(String.class);

        assertEquals("transport-ok", firstResponse);

        // The server closes the first connection.
        // Apache must establish a new connection for this request.
        assertThrows(
                Exception.class,
                () -> client.get()
                        .uri(baseUrl + "/second")
                        .retrieve()
                        .body(String.class)
        );

        assertEquals(2, dnsCalls.get());

        // The malicious DNS response must not reach the server.
        assertEquals(1, requestCount.get());
    }

    @Test
    void shouldReusePooledConnectionWithoutAdditionalDnsLookup() {

        AtomicInteger dnsCalls = new AtomicInteger();

        DnsLookup lookup = hostname -> {

            dnsCalls.incrementAndGet();

            return new InetAddress[]{
                    ip("127.0.0.1")
            };
        };

        RestClient client = createClient(lookup);

        String first = client.get()
                .uri(baseUrl + "/first")
                .retrieve()
                .body(String.class);

        String second = client.get()
                .uri(baseUrl + "/second")
                .retrieve()
                .body(String.class);

        assertEquals("transport-ok", first);
        assertEquals("transport-ok", second);

        assertEquals(2, requestCount.get());

        // Same pooled connection should not need another DNS lookup.
        assertEquals(1, dnsCalls.get());
    }

    @Test
    void shouldNotFollowRedirectsAutomatically() {

        AtomicInteger dnsCalls = new AtomicInteger();

        DnsLookup lookup = hostname -> {

            dnsCalls.incrementAndGet();

            return new InetAddress[]{
                    ip("127.0.0.1")
            };
        };

        RestClient client = createClient(lookup);

        Integer statusCode = client.get()
                .uri(baseUrl + "/redirect")
                .exchange((request, response) ->
                        response.getStatusCode().value()
                );

        assertEquals(302, statusCode);

        assertEquals(1, requestCount.get());
        assertEquals(0, redirectTargetCount.get());
        assertEquals(1, dnsCalls.get());
    }
}
