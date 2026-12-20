
package com.nexora.nexora.discovery.service;

import com.nexora.nexora.discovery.dto.ApiExecutionRequest;
import com.nexora.nexora.discovery.dto.ApiExecutionResponse;
import com.nexora.nexora.discovery.dto.ResolvedApiTarget;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import com.nexora.nexora.discovery.dto.ApiExecutionRequest;
import com.nexora.nexora.discovery.dto.ApiExecutionResponse;
import com.nexora.nexora.discovery.dto.ResolvedApiTarget;

import lombok.RequiredArgsConstructor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.util.unit.DataSize;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import tools.jackson.databind.ObjectMapper;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.ConnectException;
import java.net.SocketTimeoutException;
import java.net.http.HttpConnectTimeoutException;
import java.net.http.HttpTimeoutException;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class ApiExecutionService {

    private final EndpointResolutionService resolutionService;
    private final RestClient restClient;
    private final ObjectMapper objectMapper;

    @Value("${nexora.http.max-request-size:2MB}")
    private DataSize maxRequestSize;

    @Value("${nexora.http.max-response-size:5MB}")
    private DataSize maxResponseSize;

    private static final Set<String> BLOCKED_HEADERS = Set.of(
            "host",
            "content-length",
            "connection",
            "transfer-encoding",
            "upgrade",
            "proxy-authorization",
            "proxy-authenticate",
            "proxy-connection",
            "keep-alive",
            "te",
            "trailer"
    );

    private static final Pattern HEADER_NAME_PATTERN =
            Pattern.compile("^[!#$%&'*+.^_`|~0-9a-zA-Z-]+$");

    private void validateHeaders(Map<String, String> suppliedHeaders) {

        if (suppliedHeaders == null) {
            return;
        }

        for (Map.Entry<String, String> entry : suppliedHeaders.entrySet()) {

            String headerName = entry.getKey();
            String headerValue = entry.getValue();

            if (headerName == null
                    || headerName.isBlank()
                    || !HEADER_NAME_PATTERN.matcher(headerName).matches()) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Invalid HTTP header name"
                );
            }

            String normalizedName = headerName.toLowerCase(Locale.ROOT);

            if (BLOCKED_HEADERS.contains(normalizedName)) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "HTTP header is not permitted: " + headerName
                );
            }

            if (headerValue != null
                    && (headerValue.contains("\r")
                    || headerValue.contains("\n"))) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "HTTP header value contains invalid characters: "
                                + headerName
                );
            }
        }
    }

    public ApiExecutionResponse execute(ApiExecutionRequest request) {

        ResolvedApiTarget target = resolutionService.resolve(request);

        long requestLimit = maxRequestSize.toBytes();
        long responseLimit = maxResponseSize.toBytes();

        HttpHeaders headers = new HttpHeaders();

        validateHeaders(request.headers());

        if (request.headers() != null) {
            request.headers().forEach(headers::set);
        }

        byte[] requestBodyBytes = null;

        // Serialize and validate the outgoing request body.
        if (request.requestBody() != null) {

            try {
                requestBodyBytes =
                        objectMapper.writeValueAsBytes(request.requestBody());

            } catch (Exception ex) {

                return failure(
                        target,
                        "REQUEST_SERIALIZATION_ERROR",
                        "The request body could not be serialized."
                );
            }

            if (requestBodyBytes.length > requestLimit) {

                return failure(
                        target,
                        "REQUEST_TOO_LARGE",
                        "Request body exceeds the configured maximum of "
                                + maxRequestSize + "."
                );
            }

            if (headers.getContentType() == null) {
                headers.setContentType(MediaType.APPLICATION_JSON);
            }
        }

        HttpMethod method = HttpMethod.valueOf(
                target.httpMethod().toUpperCase()
        );

        RestClient.RequestBodySpec requestSpec = restClient
                .method(method)
                .uri(target.targetUrl())
                .headers(outgoingHeaders ->
                        outgoingHeaders.addAll(headers)
                );

        if (requestBodyBytes != null) {
            requestSpec.body(requestBodyBytes);
        }

        try {

            return requestSpec.exchange((outgoingRequest, incomingResponse) -> {

                HttpHeaders responseHeaders = incomingResponse.getHeaders();

                String contentType =
                        responseHeaders.getContentType() != null
                                ? responseHeaders.getContentType().toString()
                                : null;

                Map<String, List<String>> headerMap =
                        responseHeaders.headerSet()
                                .stream()
                                .collect(Collectors.toMap(
                                        Map.Entry::getKey,
                                        entry -> List.copyOf(entry.getValue())
                                ));

                int statusCode = incomingResponse.getStatusCode().value();

                try (InputStream inputStream = incomingResponse.getBody()) {

                    LimitedBody result = readLimited(
                            inputStream,
                            responseLimit
                    );

                    if (result.exceeded()) {

                        return new ApiExecutionResponse(
                                target.endpointId(),
                                target.serviceName(),
                                target.targetUrl(),
                                target.httpMethod(),
                                statusCode,
                                headerMap,
                                contentType,
                                null,
                                "RESPONSE_TOO_LARGE",
                                "Downstream response exceeded the configured maximum of "
                                        + maxResponseSize + "."
                        );
                    }

                    String responseBody = new String(
                            result.bytes(),
                            StandardCharsets.UTF_8
                    );

                    return new ApiExecutionResponse(
                            target.endpointId(),
                            target.serviceName(),
                            target.targetUrl(),
                            target.httpMethod(),
                            statusCode,
                            headerMap,
                            contentType,
                            responseBody,
                            "COMPLETED",
                            null
                    );

                } catch (IOException ex) {

                    throw new IllegalStateException(
                            "Unable to read downstream response.",
                            ex
                    );
                }
            });

        } catch (ResourceAccessException ex) {

            String error;

            if (hasCause(ex, HttpConnectTimeoutException.class)) {

                error = "DOWNSTREAM_CONNECT_TIMEOUT: Connection could not be established within the configured timeout.";

            } else if (hasCause(ex, HttpTimeoutException.class)
                    || hasCause(ex, SocketTimeoutException.class)) {

                error = "DOWNSTREAM_TIMEOUT: The downstream service did not respond within the configured timeout.";

            } else if (hasCause(ex, ConnectException.class)) {

                error = "DOWNSTREAM_UNAVAILABLE: Unable to establish a connection with the downstream service.";

            } else {

                error = "DOWNSTREAM_CONNECTION_ERROR: A connection error occurred while calling the downstream service.";
            }

            return failure(target, "TRANSPORT_ERROR", error);
        }
    }

    private LimitedBody readLimited(
            InputStream inputStream,
            long maximumBytes
    ) throws IOException {

        ByteArrayOutputStream outputStream = new ByteArrayOutputStream();

        byte[] buffer = new byte[8192];

        long totalBytes = 0;

        while (true) {

            long remaining = maximumBytes + 1 - totalBytes;

            if (remaining <= 0) {
                return new LimitedBody(new byte[0], true);
            }

            int bytesToRead = (int) Math.min(buffer.length, remaining);

            int bytesRead = inputStream.read(buffer, 0, bytesToRead);

            if (bytesRead == -1) {
                break;
            }

            totalBytes += bytesRead;

            if (totalBytes > maximumBytes) {
                return new LimitedBody(new byte[0], true);
            }

            outputStream.write(buffer, 0, bytesRead);
        }

        return new LimitedBody(outputStream.toByteArray(), false);
    }

    private ApiExecutionResponse failure(
            ResolvedApiTarget target,
            String status,
            String error
    ) {

        return new ApiExecutionResponse(
                target.endpointId(),
                target.serviceName(),
                target.targetUrl(),
                target.httpMethod(),
                null,
                Map.of(),
                null,
                null,
                status,
                error
        );
    }

    private boolean hasCause(
            Throwable exception,
            Class<? extends Throwable> type
    ) {

        Throwable current = exception;

        while (current != null) {

            if (type.isInstance(current)) {
                return true;
            }

            current = current.getCause();
        }

        return false;
    }

    private record LimitedBody(
            byte[] bytes,
            boolean exceeded
    ) {}
}
