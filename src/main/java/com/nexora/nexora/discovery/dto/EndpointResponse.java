package com.nexora.nexora.discovery.dto;

import java.util.List;
import java.util.Map;

public record EndpointResponse(
        Long id,
        String path,
        String httpMethod,
        String operationId,
        String summary,
        String description,
        List<ParameterResponse> parameters,
        Map<String, Object> requestSchemas,
        Map<String, Object> responseSchemas
) {}