package com.nexora.nexora.mcp.generator;

import com.nexora.nexora.discovery.entity.EndpointEntity;
import com.nexora.nexora.discovery.entity.ParameterEntity;
import lombok.RequiredArgsConstructor;
import org.springframework.ai.tool.ToolCallback;
import org.springframework.ai.tool.function.FunctionToolCallback;
import org.springframework.stereotype.Component;
import tools.jackson.databind.ObjectMapper;

import java.util.*;
import java.util.function.BiFunction;

@Component
@RequiredArgsConstructor
public class McpToolGenerator {
    private final ObjectMapper objectMapper;

    public ToolCallback generate(
            EndpointEntity endpoint,
            BiFunction<Long, Map<String, Object>, Object> executor
    ){
        String toolName = generateToolName(endpoint);
        String description = generateToolDescription(endpoint);
        String inputSchema = generateInputSchema(endpoint);

        return FunctionToolCallback.<Map<String, Object>, Object>builder(
                toolName,
                (arguments,toolContext) ->
                    executor.apply(endpoint.getId(), arguments)


        )
                .description(description)
                .inputSchema(inputSchema)
                .inputType(Map.class)
                .build();
    }

    private String generateToolName(EndpointEntity endpoint){
        String serviceName = endpoint.getService().getName();
        String operationId = endpoint.getOperationId();

        String rawName = serviceName + "_" + operationId;

        return rawName
                .toLowerCase(Locale.ROOT)
                .replaceAll("[^a-z0-9_]","_")
                .replaceAll("_+","_")
                .replaceAll("^_|_$","");
    }

    private String generateToolDescription(EndpointEntity endpoint) {
        if (endpoint.getDescription() != null
                && !endpoint.getDescription().isBlank()) {
            return endpoint.getDescription();
        }

        if (endpoint.getSummary() != null
                && !endpoint.getSummary().isBlank()) {
            return endpoint.getSummary();
        }

        return "Execute " + endpoint.getHttpMethod()
                + " operation on " + endpoint.getService().getName();
    }

    private String generateInputSchema(EndpointEntity endpoint){
        Map<String, Object> properties = new LinkedHashMap<>();
        List<String> required = new ArrayList<>();

        for(ParameterEntity parameter : endpoint.getParameters()){
            if (!"path".equalsIgnoreCase(parameter.getLocation())) {
                continue;
            }

            Map<String, Object> property = new LinkedHashMap<>();

            property.put("type", toJsonSchemaType(parameter.getType()));

            if (parameter.getDescription() != null
                    && !parameter.getDescription().isBlank()) {
                property.put("description", parameter.getDescription());

            }
            properties.put(parameter.getName(), property);

            if (parameter.isRequired()) {
                required.add(parameter.getName());
            }
        }

        Map<String, Object> schema = new LinkedHashMap<>();
        schema.put("type", "object");
        schema.put("properties", properties);

        if (!required.isEmpty()) {
            schema.put("required", required);
        }

        try {
            return objectMapper.writeValueAsString(schema);
        } catch (Exception exception) {
            throw new IllegalStateException(
                    "Failed to generate MCP input schema for endpoint "
                            + endpoint.getId(),
                    exception
            );
        }
    }

    private String toJsonSchemaType(String openApiType) {
        if (openApiType == null) {
            return "string";
        }

        return switch (openApiType.toLowerCase(Locale.ROOT)) {
            case "integer" -> "integer";
            case "number" -> "number";
            case "boolean" -> "boolean";
            case "array" -> "array";
            case "object" -> "object";
            default -> "string";
        };
    }
}
