package com.nexora.nexora.discovery.dto;

public record ResolvedApiTarget(
        Long endpointId,
        String serviceName,
        String targetUrl,
        String httpMethod
) {}