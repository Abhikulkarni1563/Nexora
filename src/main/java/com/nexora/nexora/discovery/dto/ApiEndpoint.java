
package com.nexora.nexora.discovery.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.Map;

@AllArgsConstructor
@Getter
@Setter
public class ApiEndpoint {

    private String path;

    private String httpMethod;

    private String operationId;

    private List<ApiParameter> parameters;

    private ApiRequestBody requestBody;

    private Map<String, ApiResponse> responses;
}
