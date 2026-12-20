
package com.nexora.nexora.discovery.dto;

import lombok.Getter;
import lombok.Setter;
import lombok.NoArgsConstructor;
import lombok.AllArgsConstructor;
import tools.jackson.databind.JsonNode;

import java.util.List;
import java.util.Map;

@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ApiRequestBody {

    private boolean required;

    private List<String> contentTypes;

    private Map<String, JsonNode> schemas;

    private Map<String, NormalizedSchema> normalizedSchemas;
}
