
package com.nexora.nexora.discovery.service;

import com.nexora.nexora.discovery.parser.OpenApiParser;
import com.nexora.nexora.security.DestinationValidator;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import org.springframework.http.HttpStatus;
import org.springframework.mock.http.client.MockClientHttpResponse;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.*;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;

class OpenApiImporterServiceTest {

    private static final String SERVICE_URL =
            "http://localhost:8081/v3/api-docs";

    private RestClient restClient;
    private MockRestServiceServer mockServer;

    private OpenApiParser openApiParser;
    private OpenApiImporterService importerService;

    @BeforeEach
    void setUp() {

        RestClient.Builder builder = RestClient.builder();

        mockServer = MockRestServiceServer
                .bindTo(builder)
                .build();

        restClient = builder.build();

        openApiParser = mock(OpenApiParser.class);

        DestinationValidator destinationValidator =
                new DestinationValidator(
                        "http://localhost:8081",
                        true
                );

        importerService = new OpenApiImporterService(
                restClient,
                openApiParser,
                mock(RegistryPersistenceService.class),
                destinationValidator,
                10
        );

        when(openApiParser.parse(anyString()))
                .thenReturn(mock(JsonNode.class));

        when(openApiParser.extractEndpoints(any()))
                .thenReturn(List.of());
    }

    @Test
    void shouldImportSpecificationWithinSizeLimit() {

        byte[] body = "1234567890".getBytes(StandardCharsets.UTF_8);

        mockServer.expect(requestTo(SERVICE_URL))
                .andRespond(request ->
                        new MockClientHttpResponse(
                                body,
                                HttpStatus.OK
                        )
                );

        assertDoesNotThrow(() ->
                importerService.importOpenApiSpec(SERVICE_URL)
        );

        verify(openApiParser).parse("1234567890");

        mockServer.verify();
    }

    @Test
    void shouldRejectSpecificationExceedingSizeLimit() {

        byte[] body = "12345678901".getBytes(StandardCharsets.UTF_8);

        mockServer.expect(requestTo(SERVICE_URL))
                .andRespond(request ->
                        new MockClientHttpResponse(
                                body,
                                HttpStatus.OK
                        )
                );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> importerService.importOpenApiSpec(SERVICE_URL)
        );

        assertEquals(
                HttpStatus.PAYLOAD_TOO_LARGE,
                exception.getStatusCode()
        );

        verify(openApiParser, never()).parse(anyString());

        mockServer.verify();
    }

    @Test
    void shouldRejectSpecificationWhenContentLengthExceedsLimit() {

        byte[] body = "12345678901".getBytes(StandardCharsets.UTF_8);

        mockServer.expect(requestTo(SERVICE_URL))
                .andRespond(request -> {

                    MockClientHttpResponse response =
                            new MockClientHttpResponse(
                                    body,
                                    HttpStatus.OK
                            );

                    response.getHeaders().setContentLength(11);

                    return response;
                });

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> importerService.importOpenApiSpec(SERVICE_URL)
        );

        assertEquals(
                HttpStatus.PAYLOAD_TOO_LARGE,
                exception.getStatusCode()
        );

        verify(openApiParser, never()).parse(anyString());

        mockServer.verify();
    }

    @Test
    void shouldRejectZeroMaximumResponseSize() {

        assertThrows(
                IllegalArgumentException.class,
                () -> new OpenApiImporterService(
                        restClient,
                        openApiParser,
                        mock(RegistryPersistenceService.class),
                        new DestinationValidator(
                                "http://localhost:8081",
                                true
                        ),
                        0
                )
        );
    }
}
