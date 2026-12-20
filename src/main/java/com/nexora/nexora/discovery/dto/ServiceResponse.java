package com.nexora.nexora.discovery.dto;

public record ServiceResponse(
        Long id,
        String name,
        String version,
        String description,
        String sourceSpecUrl,
        int endpointCount
) {}