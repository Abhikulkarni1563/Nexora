
package com.nexora.nexora.discovery.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ApiResponse {

    private String statusCode;

    private String description;

    private List<String> contentTypes;

    private Map<String, JsonNode> schemas;

    private Map<String, NormalizedSchema> normalizedSchemas;
}
