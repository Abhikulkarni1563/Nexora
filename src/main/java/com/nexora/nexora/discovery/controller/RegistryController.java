package com.nexora.nexora.discovery.controller;

import com.nexora.nexora.discovery.dto.*;
import com.nexora.nexora.discovery.service.RegistryQueryService;

import lombok.RequiredArgsConstructor;

import org.springframework.web.bind.annotation.*;

import com.nexora.nexora.discovery.dto.ApiExecutionRequest;
import com.nexora.nexora.discovery.dto.ApiExecutionResponse;
import com.nexora.nexora.discovery.service.ApiExecutionService;

import java.util.List;

@RestController
@RequestMapping("/registry")
@RequiredArgsConstructor
public class RegistryController {

    private final RegistryQueryService registryQueryService;

    private final ApiExecutionService apiExecutionService;

    @PostMapping("/execute")
    public ApiExecutionResponse executeApi(
            @RequestBody ApiExecutionRequest request
    ) {
        return apiExecutionService.execute(request);
    }

    // GET all registered services
    @GetMapping("/services")
    public List<ServiceResponse> getAllServices() {
        return registryQueryService.getAllServices();
    }

    // GET service by ID
    @GetMapping("/services/{serviceId}")
    public ServiceResponse getServiceById(
            @PathVariable Long serviceId) {
        return registryQueryService.getServiceById(serviceId);
    }

    // GET all endpoints of a service
    @GetMapping("/services/{serviceId}/endpoints")
    public List<EndpointResponse> getEndpointsByServiceId(
            @PathVariable Long serviceId) {
        return registryQueryService.getEndpointsByServiceId(serviceId);
    }

    // GET individual endpoint details
    @GetMapping("/endpoints/{endpointId}")
    public EndpointResponse getEndpointById(
            @PathVariable Long endpointId) {
        return registryQueryService.getEndpointById(endpointId);
    }

    @GetMapping("/search")
    public List<EndpointResponse> searchEndpoints(
            @RequestParam(required = false) String keyword,
            @RequestParam(required = false) String httpMethod,
            @RequestParam(required = false) Long serviceId
    ) {
        return registryQueryService.searchEndpoints(
                keyword,
                httpMethod,
                serviceId
        );
    }
}