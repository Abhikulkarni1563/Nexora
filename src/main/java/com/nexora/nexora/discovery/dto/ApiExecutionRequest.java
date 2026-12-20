package com.nexora.nexora.discovery.dto;

import java.util.Map;

public record ApiExecutionRequest(

        Long endpointId,

        Long serviceId,

        String operationId,

        Map<String, String> pathParams,

        Map<String, String> queryParams,

        Map<String, String> headers,

        Object requestBody

) {}