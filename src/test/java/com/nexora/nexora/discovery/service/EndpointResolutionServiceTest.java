
package com.nexora.nexora.discovery.service;

import com.nexora.nexora.discovery.dto.ApiExecutionRequest;
import com.nexora.nexora.discovery.dto.ResolvedApiTarget;
import com.nexora.nexora.discovery.entity.EndpointEntity;
import com.nexora.nexora.discovery.entity.RegisteredService;
import com.nexora.nexora.discovery.repository.EndpointRepository;
import com.nexora.nexora.discovery.repository.RegisteredServiceRepository;
import com.nexora.nexora.security.DestinationValidator;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;

import java.util.List;
import java.util.Map;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class EndpointResolutionServiceTest {

    private EndpointRepository endpointRepository;
    private RegisteredServiceRepository serviceRepository;
    private DestinationValidator destinationValidator;
    private EndpointResolutionService resolutionService;

    private RegisteredService service;
    private EndpointEntity endpoint;

    @BeforeEach
    void setUp() {
        endpointRepository = mock(EndpointRepository.class);
        serviceRepository = mock(RegisteredServiceRepository.class);
        destinationValidator = mock(DestinationValidator.class);

        resolutionService = new EndpointResolutionService(
                endpointRepository,
                serviceRepository,
                destinationValidator
        );

        service = new RegisteredService();
        service.setId(5L);
        service.setName("Question Service");
        service.setBaseUrl("http://localhost:8081");

        endpoint = new EndpointEntity();
        endpoint.setId(56L);
        endpoint.setService(service);
        endpoint.setPath("/question/getByCategory/{category}");
        endpoint.setHttpMethod("GET");
        endpoint.setOperationId("getByCategory");
    }

    private ApiExecutionRequest request(
            Long endpointId,
            Long serviceId,
            String operationId,
            Map<String, String> pathParams,
            Map<String, String> queryParams
    ) {
        return new ApiExecutionRequest(
                endpointId,
                serviceId,
                operationId,
                pathParams,
                queryParams,
                Map.of(),
                null
        );
    }


    @Test
    void shouldEncodeSpecialCharactersInPathParameters() {

        when(endpointRepository.findById(56L))
                .thenReturn(Optional.of(endpoint));

        ApiExecutionRequest request = request(
                56L,
                null,
                null,
                Map.of("category", "JAVA & SPRING"),
                Map.of()
        );

        ResolvedApiTarget target = resolutionService.resolve(request);

        assertTrue(target.targetUrl().contains("JAVA%20%26%20SPRING"));
    }

    @Test
    void shouldEncodeQueryParameterValues() {

        when(endpointRepository.findById(56L))
                .thenReturn(Optional.of(endpoint));

        ApiExecutionRequest request = request(
                56L,
                null,
                null,
                Map.of("category", "JAVA"),
                Map.of("search", "Java & Spring Boot")
        );

        ResolvedApiTarget target = resolutionService.resolve(request);

        assertTrue(target.targetUrl().contains("search=Java%20%26%20Spring%20Boot"));
    }

    @Test
    void shouldNotAllowPathParameterToChangeDestinationHost() {

        when(endpointRepository.findById(56L))
                .thenReturn(Optional.of(endpoint));

        ApiExecutionRequest request = request(
                56L,
                null,
                null,
                Map.of("category", "//evil.example"),
                Map.of()
        );

        ResolvedApiTarget target = resolutionService.resolve(request);

        java.net.URI uri = java.net.URI.create(target.targetUrl());

        assertEquals("localhost", uri.getHost());
        assertEquals(8081, uri.getPort());
        assertTrue(uri.getRawPath().startsWith("/question/getByCategory/"));
    }


    @Test
    void shouldResolveEndpointById() {

        when(endpointRepository.findById(56L))
                .thenReturn(Optional.of(endpoint));

        ApiExecutionRequest request = request(
                56L, null, null,
                Map.of("category", "JAVA"),
                Map.of()
        );

        ResolvedApiTarget target = resolutionService.resolve(request);

        assertEquals(56L, target.endpointId());
        assertEquals("Question Service", target.serviceName());
        assertEquals(
                "http://localhost:8081/question/getByCategory/JAVA",
                target.targetUrl()
        );
        assertEquals("GET", target.httpMethod());

        verify(destinationValidator, times(2))
                .validate(anyString());
    }

    @Test
    void shouldResolveEndpointByServiceAndOperationId() {

        when(serviceRepository.findById(5L))
                .thenReturn(Optional.of(service));

        when(endpointRepository
                .findAllByService_IdAndOperationIdIgnoreCase(
                        5L, "getByCategory"
                ))
                .thenReturn(List.of(endpoint));

        ApiExecutionRequest request = request(
                null, 5L, "getByCategory",
                Map.of("category", "JAVA"),
                Map.of()
        );

        ResolvedApiTarget target = resolutionService.resolve(request);

        assertEquals(56L, target.endpointId());
        assertTrue(target.targetUrl().endsWith("/JAVA"));
    }

    @Test
    void shouldRejectMissingPathParameter() {

        when(endpointRepository.findById(56L))
                .thenReturn(Optional.of(endpoint));

        ApiExecutionRequest request = request(
                56L, null, null,
                Map.of(),
                Map.of()
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> resolutionService.resolve(request)
        );

        assertTrue(exception.getReason()
                .contains("Missing required path parameter"));
    }

    @Test
    void shouldRejectUnexpectedPathParameter() {

        when(endpointRepository.findById(56L))
                .thenReturn(Optional.of(endpoint));

        ApiExecutionRequest request = request(
                56L, null, null,
                Map.of(
                        "category", "JAVA",
                        "unexpected", "value"
                ),
                Map.of()
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> resolutionService.resolve(request)
        );

        assertTrue(exception.getReason()
                .contains("Unexpected path parameter"));
    }

    @Test
    void shouldRejectRequestWithMultipleSelectors() {

        ApiExecutionRequest request = request(
                56L, 5L, "getByCategory",
                Map.of("category", "JAVA"),
                Map.of()
        );

        assertThrows(
                ResponseStatusException.class,
                () -> resolutionService.resolve(request)
        );
    }

    @Test
    void shouldRejectUnknownEndpoint() {

        when(endpointRepository.findById(999L))
                .thenReturn(Optional.empty());

        ApiExecutionRequest request = request(
                999L, null, null,
                Map.of(),
                Map.of()
        );

        assertThrows(
                ResponseStatusException.class,
                () -> resolutionService.resolve(request)
        );
    }

    @Test
    void shouldRejectAmbiguousOperationId() {

        EndpointEntity secondEndpoint = new EndpointEntity();
        secondEndpoint.setId(57L);
        secondEndpoint.setService(service);
        secondEndpoint.setOperationId("getByCategory");

        when(serviceRepository.findById(5L))
                .thenReturn(Optional.of(service));

        when(endpointRepository
                .findAllByService_IdAndOperationIdIgnoreCase(
                        5L, "getByCategory"
                ))
                .thenReturn(List.of(endpoint, secondEndpoint));

        ApiExecutionRequest request = request(
                null, 5L, "getByCategory",
                Map.of("category", "JAVA"),
                Map.of()
        );

        ResponseStatusException exception = assertThrows(
                ResponseStatusException.class,
                () -> resolutionService.resolve(request)
        );

        assertTrue(exception.getReason().contains("ambiguous"));
    }
}
