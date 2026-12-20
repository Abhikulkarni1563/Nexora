
package com.nexora.nexora.discovery.normalizer;

import com.nexora.nexora.discovery.dto.NormalizedSchema;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

import java.util.*;

@Component
public class SchemaNormalizer {

    private static final int MAX_NORMALIZATION_DEPTH = 64;
    private static final int MAX_NORMALIZATION_NODES = 20_000;

    public NormalizedSchema normalize(JsonNode schema) {
        return normalize(schema, 0, new NormalizationBudget());
    }

    private NormalizedSchema normalize(
            JsonNode schema,
            int depth,
            NormalizationBudget budget
    ) {
        if (schema == null
                || schema.isNull()
                || schema.isMissingNode()) {
            return null;
        }

        budget.visit(depth);

        NormalizedSchema result = new NormalizedSchema();

        // Preserve unresolved or recursive references.
        JsonNode referenceNode = schema.path("$ref");

        if (!referenceNode.isMissingNode()) {
            String ref = referenceNode.asString(null);

            if (ref == null || !ref.startsWith("#/")) {
                throw new IllegalArgumentException(
                        "Only local OpenAPI references are supported: " + ref
                );
            }

            result.setReferenceName(extractReferenceName(ref));
            return result;
        }

        result.setType(schema.path("type").asString(null));
        result.setFormat(schema.path("format").asString(null));
        result.setDescription(
                schema.path("description").asString(null)
        );

        // Enum values
        JsonNode enumNode = schema.path("enum");

        if (enumNode.isArray()) {
            List<String> enumValues = new ArrayList<>();

            for (JsonNode value : enumNode) {
                enumValues.add(value.isNull() ? null : value.asString());
            }

            result.setEnumValues(enumValues);
        }

        // Object properties
        JsonNode properties = schema.path("properties");

        if (properties.isObject()) {
            Map<String, NormalizedSchema> normalizedProperties =
                    new LinkedHashMap<>();

            Set<String> requiredFields = new HashSet<>();

            JsonNode requiredNode = schema.path("required");

            if (requiredNode.isArray()) {
                for (JsonNode field : requiredNode) {
                    if (field.isString()) {
                        requiredFields.add(field.asString());
                    }
                }
            }

            properties.properties().forEach(entry -> {
                String propertyName = entry.getKey();

                NormalizedSchema normalizedProperty = normalize(
                        entry.getValue(),
                        depth + 1,
                        budget
                );

                if (normalizedProperty != null) {
                    normalizedProperty.setRequired(
                            requiredFields.contains(propertyName)
                    );

                    normalizedProperties.put(
                            propertyName,
                            normalizedProperty
                    );
                }
            });

            result.setProperties(normalizedProperties);
        }

        // Array items
        JsonNode items = schema.path("items");

        if (!items.isMissingNode() && !items.isNull()) {
            result.setItems(normalize(items, depth + 1, budget));
        }

        return result;
    }

    private String extractReferenceName(String ref) {
        int lastSlash = ref.lastIndexOf('/');

        String name = lastSlash >= 0
                ? ref.substring(lastSlash + 1)
                : ref;

        // Decode JSON Pointer escaped tokens.
        return name.replace("~1", "/")
                .replace("~0", "~");
    }

    private static class NormalizationBudget {
        private int visitedNodes;

        void visit(int depth) {
            if (depth > MAX_NORMALIZATION_DEPTH) {
                throw new IllegalArgumentException(
                        "Schema normalization exceeded maximum depth of "
                                + MAX_NORMALIZATION_DEPTH
                );
            }

            visitedNodes++;

            if (visitedNodes > MAX_NORMALIZATION_NODES) {
                throw new IllegalArgumentException(
                        "Schema normalization exceeded maximum node count of "
                                + MAX_NORMALIZATION_NODES
                );
            }
        }
    }
}
