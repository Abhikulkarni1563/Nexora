package com.nexora.nexora.discovery.dto;

import java.util.List;
import java.util.Map;

public record ApiExecutionResponse(
        Long endpointId,
        String serviceName,
        String targetUrl,
        String httpMethod,
        Integer statusCode,
        Map<String, List<String>> headers,
        String contentType,
        String responseBody,
        String executionStatus,
        String executionError
) {}