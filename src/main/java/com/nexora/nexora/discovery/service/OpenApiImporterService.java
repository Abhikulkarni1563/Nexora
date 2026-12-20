
package com.nexora.nexora.discovery.service;

import com.nexora.nexora.discovery.dto.ApiEndpoint;
import com.nexora.nexora.discovery.dto.ImportResult;
import com.nexora.nexora.discovery.parser.OpenApiParser;
import com.nexora.nexora.security.DestinationValidator;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.JsonNode;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.List;

@Service
public class OpenApiImporterService {

    private static final int BUFFER_SIZE = 8192;

    private final RestClient restClient;
    private final OpenApiParser openApiParser;
    private final RegistryPersistenceService persistenceService;
    private final DestinationValidator destinationValidator;
    private final long maxResponseBytes;

    public OpenApiImporterService(
            RestClient restClient,
            OpenApiParser openApiParser,
            RegistryPersistenceService persistenceService,
            DestinationValidator destinationValidator,
            @Value("${nexora.openapi.max-response-size-bytes:5242880}")
            long maxResponseBytes
    ) {
        if (maxResponseBytes <= 0) {
            throw new IllegalArgumentException(
                    "OpenAPI maximum response size must be positive."
            );
        }

        this.restClient = restClient;
        this.openApiParser = openApiParser;
        this.persistenceService = persistenceService;
        this.destinationValidator = destinationValidator;
        this.maxResponseBytes = maxResponseBytes;
    }

    public List<ApiEndpoint> importOpenApiSpec(String serviceUrl) {

        String specification = fetchSpecification(serviceUrl);

        JsonNode root = openApiParser.parse(specification);

        return openApiParser.extractEndpoints(root);
    }

    public ImportResult importAndSave(String serviceUrl) {

        String specification = fetchSpecification(serviceUrl);

        JsonNode root = openApiParser.parse(specification);

        List<ApiEndpoint> endpoints =
                openApiParser.extractEndpoints(root);

        return persistenceService.persist(
                serviceUrl,
                root,
                endpoints
        );
    }

    /*
     * Fetch the OpenAPI specification with a strict response-size limit.
     *
     * The destination is validated before the request.
     * The shared RestClient interceptor and DNS resolver validate
     * the actual outbound request and connection as well.
     */
    private String fetchSpecification(String serviceUrl) {

        destinationValidator.validate(serviceUrl);

        return restClient.get()
                .uri(serviceUrl)
                .exchange((request, response) -> {

                    if (!response.getStatusCode().is2xxSuccessful()) {
                        throw new ResponseStatusException(
                                response.getStatusCode(),
                                "OpenAPI source returned an unsuccessful HTTP status."
                        );
                    }

                    long contentLength =
                            response.getHeaders().getContentLength();

                    // Reject immediately when Content-Length exceeds the limit.
                    if (contentLength > maxResponseBytes) {
                        throw payloadTooLarge();
                    }

                    try (InputStream inputStream = response.getBody()) {

                        byte[] responseBytes = readBounded(
                                inputStream,
                                maxResponseBytes
                        );

                        return new String(
                                responseBytes,
                                StandardCharsets.UTF_8
                        );

                    } catch (IOException ex) {
                        throw new IllegalStateException(
                                "Failed to read OpenAPI specification.",
                                ex
                        );
                    }
                });
    }

    /*
     * Read the response incrementally.
     *
     * This enforces the limit even if:
     * - Content-Length is missing.
     * - Content-Length is incorrect.
     * - The server streams an oversized response.
     */
    private byte[] readBounded(
            InputStream inputStream,
            long maxBytes
    ) throws IOException {

        ByteArrayOutputStream outputStream =
                new ByteArrayOutputStream(
                        (int) Math.min(maxBytes, BUFFER_SIZE)
                );

        byte[] buffer = new byte[BUFFER_SIZE];

        long totalBytes = 0;
        int bytesRead;

        while ((bytesRead = inputStream.read(buffer)) != -1) {

            totalBytes += bytesRead;

            if (totalBytes > maxBytes) {
                throw payloadTooLarge();
            }

            outputStream.write(buffer, 0, bytesRead);
        }

        return outputStream.toByteArray();
    }

    private ResponseStatusException payloadTooLarge() {
        return new ResponseStatusException(
                HttpStatus.PAYLOAD_TOO_LARGE,
                "OpenAPI specification exceeds the maximum allowed size of "
                        + maxResponseBytes + " bytes."
        );
    }

    // Temporary testing method
    public JsonNode resolveSchemaFromService(
            String serviceUrl,
            String schemaName
    ) {

        String specification = fetchSpecification(serviceUrl);

        JsonNode root = openApiParser.parse(specification);

        return openApiParser.resolveSchema(root, schemaName);
    }

    // Test an arbitrary nested schema node
    public JsonNode resolveRequestBodySchema(
            String serviceUrl,
            String path,
            String method,
            String contentType
    ) {

        String specification = fetchSpecification(serviceUrl);

        JsonNode root = openApiParser.parse(specification);

        JsonNode schema = root
                .path("paths")
                .path(path)
                .path(method.toLowerCase())
                .path("requestBody")
                .path("content")
                .path(contentType)
                .path("schema");

        if (schema.isMissingNode()) {
            throw new IllegalArgumentException(
                    "Request-body schema not found"
            );
        }

        return openApiParser.resolveSchemaNode(root, schema);
    }
}
