
package com.nexora.nexora.discovery.service;

import com.nexora.nexora.discovery.dto.ApiExecutionRequest;
import com.nexora.nexora.discovery.dto.ApiExecutionResponse;
import com.nexora.nexora.discovery.dto.ResolvedApiTarget;

import com.sun.net.httpserver.HttpServer;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClient;
import org.springframework.util.unit.DataSize;

import tools.jackson.databind.ObjectMapper;

import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;
import org.springframework.web.server.ResponseStatusException;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
class ApiExecutionServiceTest {

    private EndpointResolutionService endpointResolutionService;
    private ApiExecutionService apiExecutionService;
    private HttpServer server;

    private String baseUrl;

    @BeforeEach
    void setUp() throws Exception {

        endpointResolutionService = mock(EndpointResolutionService.class);

        server = HttpServer.create(
                new InetSocketAddress("127.0.0.1", 0), 0
        );

        server.start();

        baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();

        RestClient restClient = RestClient.builder().build();

        apiExecutionService = new ApiExecutionService(
                endpointResolutionService,
                restClient,
                new ObjectMapper()
        );

        ReflectionTestUtils.setField(
                apiExecutionService,
                "maxRequestSize",
                DataSize.ofBytes(2 * 1024 * 1024)
        );

        ReflectionTestUtils.setField(
                apiExecutionService,
                "maxResponseSize",
                DataSize.ofBytes(5 * 1024 * 1024)
        );
    }

    @AfterEach
    void tearDown() {
        if (server != null) {
            server.stop(0);
        }
    }

    private void mockTarget(String path, String method) {

        ResolvedApiTarget target = new ResolvedApiTarget(
                56L,
                "Question Service",
                baseUrl + path,
                method
        );

        when(endpointResolutionService.resolve(any()))
                .thenReturn(target);
    }

    private ApiExecutionRequest request(
            Long endpointId,
            Map<String, String> headers,
            Object body
    ) {
        return new ApiExecutionRequest(
                endpointId,
                null,
                null,
                Map.of(),
                Map.of(),
                headers,
                body
        );
    }

    private void respond(int status, String responseBody)
            throws IOException {

        server.createContext("/test", exchange -> {

            byte[] bytes = responseBody.getBytes(StandardCharsets.UTF_8);

            exchange.getResponseHeaders().set(
                    "Content-Type",
                    "application/json"
            );

            exchange.sendResponseHeaders(status, bytes.length);

            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
    }


    @Test
    void shouldRejectHostHeader() {

        mockTarget("/test", "GET");

        ApiExecutionRequest request = request(
                56L,
                Map.of("Host", "evil.example"),
                null
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> apiExecutionService.execute(request)
        );

        assertEquals(400, exception.getStatusCode().value());
        assertTrue(exception.getReason().contains("not permitted"));
    }

    @Test
    void shouldRejectContentLengthHeader() {

        mockTarget("/test", "POST");

        ApiExecutionRequest request = request(
                56L,
                Map.of("Content-Length", "999999"),
                Map.of("name", "test")
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> apiExecutionService.execute(request)
        );

        assertEquals(400, exception.getStatusCode().value());
    }

    @Test
    void shouldRejectConnectionHeaderCaseInsensitively() {

        mockTarget("/test", "GET");

        ApiExecutionRequest request = request(
                56L,
                Map.of("cOnNeCtIoN", "close"),
                null
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> apiExecutionService.execute(request)
        );

        assertEquals(400, exception.getStatusCode().value());
    }

    @Test
    void shouldRejectHeaderValueContainingCarriageReturnOrNewline() {

        mockTarget("/test", "GET");

        ApiExecutionRequest request = request(
                56L,
                Map.of("X-Custom", "value\r\nInjected: true"),
                null
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> apiExecutionService.execute(request)
        );

        assertEquals(400, exception.getStatusCode().value());
    }


    @Test
    void shouldExecuteGetRequestSuccessfully() throws Exception {

        respond(200, "{\"message\":\"success\"}");

        mockTarget("/test", "GET");

        ApiExecutionResponse response =
                apiExecutionService.execute(
                        request(56L, Map.of(), null)
                );

        assertEquals(200, response.statusCode());
        assertEquals("COMPLETED", response.executionStatus());
        assertTrue(response.responseBody().contains("success"));
    }

    @Test
    void shouldExecutePostRequestWithJsonBody() throws Exception {

        server.createContext("/test", exchange -> {

            String receivedBody = new String(
                    exchange.getRequestBody().readAllBytes(),
                    StandardCharsets.UTF_8
            );

            byte[] responseBytes = receivedBody.getBytes(
                    StandardCharsets.UTF_8
            );

            exchange.getResponseHeaders().set(
                    "Content-Type",
                    "application/json"
            );

            exchange.sendResponseHeaders(200, responseBytes.length);

            exchange.getResponseBody().write(responseBytes);
            exchange.close();
        });

        mockTarget("/test", "POST");

        ApiExecutionResponse response =
                apiExecutionService.execute(
                        request(
                                56L,
                                Map.of(),
                                Map.of("category", "JAVA")
                        )
                );

        assertEquals(200, response.statusCode());
        assertEquals("COMPLETED", response.executionStatus());
        assertTrue(response.responseBody().contains("JAVA"));
    }

    @Test
    void shouldReturnDownstream404WithoutThrowing() throws Exception {

        respond(404, "{\"error\":\"Not found\"}");

        mockTarget("/test", "GET");

        ApiExecutionResponse response =
                apiExecutionService.execute(
                        request(56L, Map.of(), null)
                );

        assertEquals(404, response.statusCode());
        assertEquals("COMPLETED", response.executionStatus());
    }

    @Test
    void shouldReturnDownstream500WithoutThrowing() throws Exception {

        respond(500, "{\"error\":\"Internal server error\"}");

        mockTarget("/test", "GET");

        ApiExecutionResponse response =
                apiExecutionService.execute(
                        request(56L, Map.of(), null)
                );

        assertEquals(500, response.statusCode());
        assertEquals("COMPLETED", response.executionStatus());
    }

    @Test
    void shouldRejectRequestBodyExceedingLimit() {

        mockTarget("/test", "POST");

        ReflectionTestUtils.setField(
                apiExecutionService,
                "maxRequestSize",
                DataSize.ofBytes(5)
        );

        ApiExecutionResponse response =
                apiExecutionService.execute(
                        request(
                                56L,
                                Map.of(),
                                Map.of("message", "This is too large")
                        )
                );

        assertEquals(
                "REQUEST_TOO_LARGE",
                response.executionStatus()
        );

        assertNull(response.statusCode());
    }

    @Test
    void shouldRejectResponseExceedingLimit() throws Exception {

        respond(200, "X".repeat(1000));

        mockTarget("/test", "GET");

        ReflectionTestUtils.setField(
                apiExecutionService,
                "maxResponseSize",
                DataSize.ofBytes(100)
        );

        ApiExecutionResponse response =
                apiExecutionService.execute(
                        request(56L, Map.of(), null)
                );

        assertEquals(
                "RESPONSE_TOO_LARGE",
                response.executionStatus()
        );
    }
}
