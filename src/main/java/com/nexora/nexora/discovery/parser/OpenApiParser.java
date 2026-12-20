
package com.nexora.nexora.discovery.parser;

import com.nexora.nexora.discovery.dto.*;
import com.nexora.nexora.discovery.normalizer.SchemaNormalizer;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.node.ArrayNode;
import tools.jackson.databind.node.ObjectNode;

import java.util.*;

@Component
public class OpenApiParser {

    private static final int MAX_RESOLUTION_DEPTH = 64;
    private static final int MAX_RESOLUTION_NODES = 20_000;

    private static final Set<String> HTTP_METHODS = Set.of(
            "get", "post", "put", "delete",
            "patch", "options", "head", "trace"
    );

    private final ObjectMapper objectMapper;
    private final SchemaNormalizer schemaNormalizer;

    public OpenApiParser(
            ObjectMapper objectMapper,
            SchemaNormalizer schemaNormalizer
    ) {
        this.objectMapper = objectMapper;
        this.schemaNormalizer = schemaNormalizer;
    }

    // --------------------------------------------------
    // PARSE OPENAPI SPECIFICATION
    // --------------------------------------------------

    public JsonNode parse(String specification) {
        if (specification == null || specification.isBlank()) {
            throw new IllegalArgumentException(
                    "OpenAPI specification cannot be empty"
            );
        }

        try {
            JsonNode root = objectMapper.readTree(specification);

            if (root == null || !root.isObject()) {
                throw new IllegalArgumentException(
                        "OpenAPI specification must be a JSON object"
                );
            }

            return root;

        } catch (IllegalArgumentException e) {
            throw e;
        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Failed to parse OpenAPI specification", e
            );
        }
    }

    // --------------------------------------------------
    // LOCAL REFERENCE RESOLUTION
    // --------------------------------------------------

    public JsonNode resolveReference(JsonNode root, String ref) {
        if (root == null || ref == null || !ref.startsWith("#/")) {
            throw new IllegalArgumentException(
                    "Only local OpenAPI references are supported: " + ref
            );
        }

        JsonNode resolvedNode = root.at(ref.substring(1));

        if (resolvedNode == null || resolvedNode.isMissingNode()) {
            throw new IllegalArgumentException(
                    "Unable to resolve OpenAPI reference: " + ref
            );
        }

        return resolvedNode;
    }

    public JsonNode resolveSchema(JsonNode root, String schemaName) {

        JsonNode schema = root
                .path("components")
                .path("schemas")
                .path(schemaName);

        if (schema.isMissingNode() || schema.isNull()) {
            throw new IllegalArgumentException(
                    "Schema not found: " + schemaName
            );
        }

        // Register the root schema before resolving its children.
        String escapedName = schemaName
                .replace("~", "~0")
                .replace("/", "~1");

        String rootReference =
                "#/components/schemas/" + escapedName;

        Set<String> resolvingRefs = new HashSet<>();
        resolvingRefs.add(rootReference);

        return resolve(
                root,
                schema,
                new ResolutionBudget(),
                resolvingRefs,
                0
        );
    }

    public JsonNode resolveSchemaNode(JsonNode root, JsonNode schema) {
        return resolve(root, schema, new ResolutionBudget(),
                new HashSet<>(), 0);
    }

    // --------------------------------------------------
    // BOUNDED RECURSIVE RESOLVER
    // --------------------------------------------------

    private JsonNode resolve(
            JsonNode root,
            JsonNode node,
            ResolutionBudget budget,
            Set<String> resolvingRefs,
            int depth
    ) {
        if (node == null || node.isNull() || node.isMissingNode()) {
            return node;
        }

        budget.visit(depth);

        if (node.isObject() && node.has("$ref")) {
            JsonNode refNode = node.path("$ref");

            if (!refNode.isString()) {
                throw new IllegalArgumentException(
                        "OpenAPI $ref must be a string"
                );
            }

            String ref = refNode.asString();

            // Reject external references.
            if (!ref.startsWith("#/")) {
                throw new IllegalArgumentException(
                        "Only local OpenAPI references are supported: " + ref
                );
            }

            // Preserve recursive references instead of infinitely expanding.
            if (resolvingRefs.contains(ref)) {
                // Preserve recursive references without expanding them.
                return objectMapper.createObjectNode()
                        .put("$ref", ref);
            }

            resolvingRefs.add(ref);

            try {
                JsonNode referencedNode = resolveReference(root, ref);

                JsonNode resolvedReference = resolve(
                        root,
                        referencedNode,
                        budget,
                        resolvingRefs,
                        depth + 1
                );

                // OpenAPI Reference Object siblings are not merged here.
                // Preserve the referenced object's content.
                return resolvedReference;

            } finally {
                resolvingRefs.remove(ref);
            }
        }

        if (node.isObject()) {
            ObjectNode resolvedObject =
                    objectMapper.createObjectNode();

            node.properties().forEach(entry -> {
                JsonNode resolvedChild = resolve(
                        root,
                        entry.getValue(),
                        budget,
                        resolvingRefs,
                        depth + 1
                );

                resolvedObject.set(entry.getKey(), resolvedChild);
            });

            return resolvedObject;
        }

        if (node.isArray()) {
            ArrayNode resolvedArray =
                    objectMapper.createArrayNode();

            for (JsonNode element : node) {
                resolvedArray.add(resolve(
                        root,
                        element,
                        budget,
                        resolvingRefs,
                        depth + 1
                ));
            }

            return resolvedArray;
        }

        return node;
    }

    private static class ResolutionBudget {
        private int visitedNodes;

        void visit(int depth) {
            if (depth > MAX_RESOLUTION_DEPTH) {
                throw new IllegalArgumentException(
                        "OpenAPI reference resolution exceeded maximum depth of "
                                + MAX_RESOLUTION_DEPTH
                );
            }

            visitedNodes++;

            if (visitedNodes > MAX_RESOLUTION_NODES) {
                throw new IllegalArgumentException(
                        "OpenAPI reference resolution exceeded maximum node count of "
                                + MAX_RESOLUTION_NODES
                );
            }
        }
    }

    // --------------------------------------------------
    // PATH ITEM REFERENCE RESOLUTION
    // --------------------------------------------------

    private JsonNode resolvePathItem(JsonNode root, JsonNode pathItem) {
        if (!pathItem.isObject() || !pathItem.has("$ref")) {
            return pathItem;
        }

        JsonNode resolved = resolveSchemaNode(root, pathItem);

        if (!resolved.isObject()) {
            throw new IllegalArgumentException(
                    "Referenced Path Item must be an object"
            );
        }

        // Path Item $ref siblings are retained as local overrides.
        ObjectNode merged = objectMapper.createObjectNode();

        resolved.properties().forEach(entry ->
                merged.set(entry.getKey(), entry.getValue())
        );

        pathItem.properties().forEach(entry -> {
            if (!entry.getKey().equals("$ref")) {
                merged.set(entry.getKey(), entry.getValue());
            }
        });

        return merged;
    }

    // --------------------------------------------------
    // RESPONSE EXTRACTION
    // --------------------------------------------------

    private Map<String, ApiResponse> extractResponses(
            JsonNode operation,
            JsonNode root
    ) {
        Map<String, ApiResponse> responses = new LinkedHashMap<>();

        JsonNode responsesNode = operation.path("responses");

        if (!responsesNode.isObject()) {
            return responses;
        }

        responsesNode.properties().forEach(responseEntry -> {
            String statusCode = responseEntry.getKey();

            JsonNode responseNode = resolveSchemaNode(
                    root,
                    responseEntry.getValue()
            );

            if (!responseNode.isObject()) {
                throw new IllegalArgumentException(
                        "Invalid response definition for status " + statusCode
                );
            }

            String description =
                    responseNode.path("description").asString(null);

            List<String> contentTypes = new ArrayList<>();

            Map<String, JsonNode> schemas = new LinkedHashMap<>();

            Map<String, NormalizedSchema> normalizedSchemas =
                    new LinkedHashMap<>();

            JsonNode content = responseNode.path("content");

            if (content.isObject()) {
                content.properties().forEach(contentEntry -> {
                    String contentType = contentEntry.getKey();

                    JsonNode schema =
                            contentEntry.getValue().path("schema");

                    if (!schema.isMissingNode()) {
                        schemas.put(contentType, schema);

                        JsonNode resolvedSchema =
                                resolveSchemaNode(root, schema);

                        NormalizedSchema normalized =
                                schemaNormalizer.normalize(resolvedSchema);

                        normalizedSchemas.put(contentType, normalized);
                        contentTypes.add(contentType);
                    }
                });
            }

            responses.put(statusCode, new ApiResponse(
                    statusCode,
                    description,
                    contentTypes,
                    schemas,
                    normalizedSchemas
            ));
        });

        return responses;
    }

    // --------------------------------------------------
    // REQUEST BODY EXTRACTION
    // --------------------------------------------------

    private ApiRequestBody extractRequestBody(
            JsonNode operation,
            JsonNode root
    ) {
        JsonNode requestBodyNode = operation.path("requestBody");

        if (requestBodyNode.isMissingNode()
                || requestBodyNode.isNull()) {
            return null;
        }

        requestBodyNode = resolveSchemaNode(root, requestBodyNode);

        if (!requestBodyNode.isObject()) {
            throw new IllegalArgumentException(
                    "Invalid request body definition"
            );
        }

        boolean requestBodyRequired =
                requestBodyNode.path("required").asBoolean(false);

        List<String> contentTypes = new ArrayList<>();

        Map<String, JsonNode> schemas = new LinkedHashMap<>();

        Map<String, NormalizedSchema> normalizedSchemas =
                new LinkedHashMap<>();

        JsonNode content = requestBodyNode.path("content");

        if (content.isObject()) {
            content.properties().forEach(contentEntry -> {
                String contentType = contentEntry.getKey();

                JsonNode schema =
                        contentEntry.getValue().path("schema");

                if (!schema.isMissingNode()) {
                    schemas.put(contentType, schema);

                    JsonNode resolvedSchema =
                            resolveSchemaNode(root, schema);

                    NormalizedSchema normalized =
                            schemaNormalizer.normalize(resolvedSchema);

                    normalizedSchemas.put(contentType, normalized);
                    contentTypes.add(contentType);
                }
            });
        }

        return new ApiRequestBody(
                requestBodyRequired,
                contentTypes,
                schemas,
                normalizedSchemas
        );
    }

    // --------------------------------------------------
    // PARAMETER EXTRACTION
    // --------------------------------------------------

    private List<ApiParameter> extractParameters(
            JsonNode operation,
            JsonNode pathNode,
            JsonNode root
    ) {
        Map<String, JsonNode> parameterMap = new LinkedHashMap<>();

        addParameters(parameterMap, pathNode.path("parameters"), root);
        addParameters(parameterMap, operation.path("parameters"), root);

        List<ApiParameter> parameters = new ArrayList<>();

        for (JsonNode parameterNode : parameterMap.values()) {
            String name = parameterNode.path("name").asString(null);
            String location = parameterNode.path("in").asString(null);

            if (name == null || location == null) {
                throw new IllegalArgumentException(
                        "OpenAPI parameter must contain name and in"
                );
            }

            boolean required =
                    parameterNode.path("required").asBoolean(false);

            JsonNode schema = parameterNode.path("schema");

            String type = schema.path("type").asString(null);
            String format = schema.path("format").asString(null);
            String description =
                    parameterNode.path("description").asString(null);

            parameters.add(new ApiParameter(
                    name,
                    location,
                    type,
                    format,
                    required,
                    description
            ));
        }

        return parameters;
    }

    private void addParameters(
            Map<String, JsonNode> parameterMap,
            JsonNode parameterNodes,
            JsonNode root
    ) {
        if (!parameterNodes.isArray()) {
            return;
        }

        for (JsonNode parameter : parameterNodes) {
            JsonNode resolvedParameter =
                    resolveSchemaNode(root, parameter);

            String name =
                    resolvedParameter.path("name").asString(null);

            String location =
                    resolvedParameter.path("in").asString(null);

            if (name == null || location == null) {
                throw new IllegalArgumentException(
                        "OpenAPI parameter must contain name and in"
                );
            }

            String key = name + ":" + location;

            parameterMap.put(key, resolvedParameter);
        }
    }

    // --------------------------------------------------
    // ENDPOINT EXTRACTION
    // --------------------------------------------------

    public List<ApiEndpoint> extractEndpoints(JsonNode root) {
        List<ApiEndpoint> endpoints = new ArrayList<>();

        JsonNode paths = root.path("paths");

        if (!paths.isObject()) {
            return endpoints;
        }

        paths.properties().forEach(pathEntry -> {
            String path = pathEntry.getKey();

            JsonNode pathNode =
                    resolvePathItem(root, pathEntry.getValue());

            if (!pathNode.isObject()) {
                return;
            }

            pathNode.properties().forEach(methodEntry -> {
                String method =
                        methodEntry.getKey().toLowerCase(Locale.ROOT);

                if (!HTTP_METHODS.contains(method)) {
                    return;
                }

                JsonNode operation = methodEntry.getValue();

                ApiRequestBody requestBody =
                        extractRequestBody(operation, root);

                Map<String, ApiResponse> responses =
                        extractResponses(operation, root);

                List<ApiParameter> parameters =
                        extractParameters(operation, pathNode, root);

                String operationId =
                        operation.path("operationId").asString(null);

                endpoints.add(new ApiEndpoint(
                        path,
                        method.toUpperCase(Locale.ROOT),
                        operationId,
                        parameters,
                        requestBody,
                        responses
                ));
            });
        });

        return endpoints;
    }

    // --------------------------------------------------
    // DEBUG PRINT
    // --------------------------------------------------

    public void printApiDetails(JsonNode root) {
        System.out.println(
                "OpenAPI Version: " + root.path("openapi").asString()
        );

        System.out.println(
                "API Title: " + root.path("info").path("title").asString()
        );

        System.out.println(
                "API Version: " + root.path("info").path("version").asString()
        );

        JsonNode paths = root.path("paths");

        if (!paths.isObject()) {
            return;
        }

        paths.properties().forEach(pathEntry -> {
            String path = pathEntry.getKey();

            JsonNode pathNode =
                    resolvePathItem(root, pathEntry.getValue());

            pathNode.properties().forEach(methodEntry -> {
                String method =
                        methodEntry.getKey().toLowerCase(Locale.ROOT);

                if (!HTTP_METHODS.contains(method)) {
                    return;
                }

                JsonNode operation = methodEntry.getValue();

                System.out.println(
                        method.toUpperCase(Locale.ROOT) + " " + path
                );

                System.out.println(
                        "Operation ID: "
                                + operation.path("operationId").asString()
                );
            });
        });
    }
}
