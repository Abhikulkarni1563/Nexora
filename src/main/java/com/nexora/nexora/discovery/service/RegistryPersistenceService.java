
package com.nexora.nexora.discovery.service;

import com.nexora.nexora.discovery.dto.*;
import com.nexora.nexora.discovery.entity.*;
import com.nexora.nexora.discovery.repository.RegisteredServiceRepository;

import lombok.RequiredArgsConstructor;

import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import tools.jackson.databind.JsonNode;

import java.net.URI;
import java.util.*;
import com.nexora.nexora.security.DestinationValidator;

@Service
@RequiredArgsConstructor
public class RegistryPersistenceService {

    private final RegisteredServiceRepository serviceRepository;

    private final DestinationValidator destinationValidator;

    @Transactional
    public ImportResult persist(
            String sourceSpecUrl,
            JsonNode openApiRoot,
            List<ApiEndpoint> discoveredEndpoints
    ) {

        // 1. Extract service metadata
        JsonNode info = openApiRoot.path("info");

        String serviceName =
                info.path("title").asString("Unnamed Service");

        String version =
                info.path("version").asString(null);

        String description =
                info.path("description").asString(null);
        String baseUrl = resolveBaseUrl(openApiRoot, sourceSpecUrl);
        destinationValidator.validate(baseUrl);
        // 2. Find existing service or create a new one
        Optional<RegisteredService> existingService =
                serviceRepository.findBySourceSpecUrl(sourceSpecUrl);

        RegisteredService service =
                existingService.orElseGet(RegisteredService::new);

// 3. Update service metadata
        service.setName(serviceName);
        service.setVersion(version);
        service.setDescription(description);
        service.setSourceSpecUrl(sourceSpecUrl);
        service.setBaseUrl(baseUrl);

// 4. Remove old endpoints correctly
        if (existingService.isPresent()) {

            while (!service.getEndpoints().isEmpty()) {

                EndpointEntity oldEndpoint = service.getEndpoints().get(0);

                service.removeEndpoint(oldEndpoint);
            }

            // Execute orphan deletions before inserting replacements
            serviceRepository.flush();
        }
        // 4. Convert DTOs into entities
        for (ApiEndpoint apiEndpoint : discoveredEndpoints) {

            EndpointEntity endpoint = new EndpointEntity();

            endpoint.setPath(apiEndpoint.getPath());
            endpoint.setHttpMethod(apiEndpoint.getHttpMethod());
            endpoint.setOperationId(apiEndpoint.getOperationId());

            // 5. Request schemas
            endpoint.setRequestSchemas(
                    buildRequestSchemas(apiEndpoint.getRequestBody())
            );

            // 6. Response schemas
            endpoint.setResponseSchemas(
                    buildResponseSchemas(apiEndpoint.getResponses())
            );

            // 7. Parameters
            if (apiEndpoint.getParameters() != null) {

                for (ApiParameter apiParameter :
                        apiEndpoint.getParameters()) {

                    ParameterEntity parameter = new ParameterEntity();

                    parameter.setName(apiParameter.getName());
                    parameter.setLocation(apiParameter.getLocation());
                    parameter.setType(apiParameter.getType());
                    parameter.setFormat(apiParameter.getFormat());
                    parameter.setDescription(
                            apiParameter.getDescription()
                    );
                    parameter.setRequired(apiParameter.isRequired());

                    endpoint.addParameter(parameter);
                }
            }

            // 8. Maintain relationship
            service.addEndpoint(endpoint);
        }

        // 9. Save service, endpoints and parameters
        RegisteredService savedService =
                serviceRepository.saveAndFlush(service);

        return new ImportResult(
                savedService.getId(),
                savedService.getName(),
                savedService.getEndpoints().size()
        );
    }

    private String resolveBaseUrl(
            JsonNode openApiRoot,
            String sourceSpecUrl
    ) {

        // First preference: OpenAPI servers configuration
        JsonNode servers = openApiRoot.path("servers");

        if (servers.isArray() && !servers.isEmpty()) {

            String serverUrl = servers.get(0)
                    .path("url")
                    .asString(null);

            if (serverUrl != null && !serverUrl.isBlank()) {

                URI serverUri = URI.create(serverUrl.trim());

                // Resolve relative server URLs against the spec URL
                if (!serverUri.isAbsolute()) {
                    serverUri = URI.create(sourceSpecUrl)
                            .resolve(serverUri);
                }

                return serverUri.toString().replaceAll("/+$", "");
            }
        }

        // Fallback: derive from OpenAPI specification URL
        URI specUri = URI.create(sourceSpecUrl);

        String path = specUri.getPath();

        if (path != null) {
            if (path.endsWith("/v3/api-docs")) {
                path = path.substring(
                        0,
                        path.length() - "/v3/api-docs".length()
                );
            } else if (path.endsWith("/v3/api-docs/")) {
                path = path.substring(
                        0,
                        path.length() - "/v3/api-docs/".length()
                );
            }
        }

        try {
            return new URI(
                    specUri.getScheme(),
                    specUri.getAuthority(),
                    path,
                    null,
                    null
            ).toString().replaceAll("/+$", "");

        } catch (Exception e) {
            throw new IllegalArgumentException(
                    "Unable to resolve service base URL: " + sourceSpecUrl,
                    e
            );
        }
    }

    private Map<String, Object> buildRequestSchemas(
            ApiRequestBody requestBody
    ) {

        Map<String, Object> schemas = new LinkedHashMap<>();

        if (requestBody == null ||
                requestBody.getNormalizedSchemas() == null) {
            return schemas;
        }

        requestBody.getNormalizedSchemas().forEach(
                (contentType, schema) ->
                        schemas.put(contentType, toSchemaMap(schema))
        );

        return schemas;
    }

    private Map<String, Object> buildResponseSchemas(
            Map<String, ApiResponse> responses
    ) {

        Map<String, Object> responseSchemas =
                new LinkedHashMap<>();

        if (responses == null) {
            return responseSchemas;
        }

        responses.forEach((statusCode, response) -> {

            Map<String, Object> responseNode =
                    new LinkedHashMap<>();

            responseNode.put(
                    "description",
                    response.getDescription()
            );

            responseNode.put(
                    "contentTypes",
                    response.getContentTypes()
            );

            Map<String, Object> mediaSchemas =
                    new LinkedHashMap<>();

            if (response.getNormalizedSchemas() != null) {

                response.getNormalizedSchemas().forEach(
                        (contentType, schema) ->
                                mediaSchemas.put(
                                        contentType,
                                        toSchemaMap(schema)
                                )
                );
            }

            responseNode.put("schemas", mediaSchemas);

            responseSchemas.put(statusCode, responseNode);
        });

        return responseSchemas;
    }

    // Convert NormalizedSchema DTO recursively into Java Maps
    private Map<String, Object> toSchemaMap(
            NormalizedSchema schema
    ) {

        Map<String, Object> result = new LinkedHashMap<>();

        if (schema == null) {
            return result;
        }

        result.put("type", schema.getType());
        result.put("format", schema.getFormat());
        result.put("description", schema.getDescription());
        result.put("required", schema.isRequired());
        result.put("enumValues", schema.getEnumValues());
        result.put("referenceName", schema.getReferenceName());

        // Nested properties
        Map<String, Object> properties = new LinkedHashMap<>();

        if (schema.getProperties() != null) {

            schema.getProperties().forEach(
                    (name, propertySchema) ->
                            properties.put(
                                    name,
                                    toSchemaMap(propertySchema)
                            )
            );
        }

        result.put("properties", properties);

        // Array items
        if (schema.getItems() != null) {
            result.put(
                    "items",
                    toSchemaMap(schema.getItems())
            );
        } else {
            result.put("items", null);
        }

        return result;
    }
}
