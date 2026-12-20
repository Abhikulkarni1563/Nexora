package com.nexora.nexora.mcp.executor;

import com.nexora.nexora.discovery.dto.ApiExecutionRequest;
import com.nexora.nexora.discovery.dto.ApiExecutionResponse;
import com.nexora.nexora.discovery.service.ApiExecutionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.Map;

@Service
@RequiredArgsConstructor
public class DynamicMcpToolExecutor {

    private final ApiExecutionService apiExecutionService;

    public Object execute(
            Long endpointId,
            Map<String, Object> arguments
    ){
        if(endpointId == null){
            throw new IllegalArgumentException(
                    "Endpoint ID is required");
        }

        if(arguments == null){
            arguments = Map.of();
        }

        Map<String, String> pathParams = new LinkedHashMap<>();

        for (Map.Entry<String, Object> entry : arguments.entrySet()) {

            String parameterName = entry.getKey();
            Object parameterValue = entry.getValue();

            if (parameterName == null || parameterName.isBlank()) {
                throw new IllegalArgumentException(
                        "Parameter name cannot be empty"
                );
            }

            if (parameterValue == null) {
                throw new IllegalArgumentException(
                        "Parameter value cannot be null: " + parameterName
                );
            }

            if (!(parameterValue instanceof String
                    || parameterValue instanceof Number
                    || parameterValue instanceof Boolean)) {

                throw new IllegalArgumentException(
                        "Unsupported path parameter value: " + parameterName
                );
            }

            pathParams.put(
                    parameterName,
                    String.valueOf(parameterValue)
            );
        }

        ApiExecutionRequest request = new ApiExecutionRequest(
                endpointId,
                null,
                null,
                pathParams,
                Map.of(),
                Map.of(),
                null
        );

        ApiExecutionResponse response =
                apiExecutionService.execute(request);

        return response;
    }
}
