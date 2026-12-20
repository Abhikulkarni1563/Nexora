
package com.nexora.nexora.discovery.service;

import com.nexora.nexora.discovery.dto.ApiExecutionRequest;
import com.nexora.nexora.discovery.dto.ResolvedApiTarget;
import com.nexora.nexora.discovery.entity.EndpointEntity;
import com.nexora.nexora.discovery.entity.RegisteredService;
import com.nexora.nexora.discovery.repository.EndpointRepository;
import com.nexora.nexora.discovery.repository.RegisteredServiceRepository;
import com.nexora.nexora.security.DestinationValidator;

import lombok.RequiredArgsConstructor;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.web.util.UriComponentsBuilder;

import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.springframework.web.util.UriUtils;
import java.nio.charset.StandardCharsets;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class EndpointResolutionService {

    private final EndpointRepository endpointRepository;
    private final RegisteredServiceRepository serviceRepository;
    private final DestinationValidator destinationValidator;

    private static final Pattern PATH_VARIABLE_PATTERN =
            Pattern.compile("\\{([^/{}]+)}");

    public ResolvedApiTarget resolve(ApiExecutionRequest request) {

        if (request == null) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Execution request is required"
            );
        }

        boolean hasEndpointId = request.endpointId() != null;

        boolean hasServiceAndOperation =
                request.serviceId() != null &&
                        request.operationId() != null &&
                        !request.operationId().isBlank();

        if (hasEndpointId == hasServiceAndOperation) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Provide either endpointId OR serviceId and operationId"
            );
        }

        EndpointEntity endpoint;

        // Resolve endpoint using endpointId.
        if (hasEndpointId) {

            endpoint = endpointRepository.findById(request.endpointId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Endpoint not found"
                    ));

        } else {

            // Resolve endpoint using serviceId and operationId.
            serviceRepository.findById(request.serviceId())
                    .orElseThrow(() -> new ResponseStatusException(
                            HttpStatus.NOT_FOUND,
                            "Service not found"
                    ));

            var matches = endpointRepository
                    .findAllByService_IdAndOperationIdIgnoreCase(
                            request.serviceId(),
                            request.operationId().trim()
                    );

            if (matches.isEmpty()) {
                throw new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Operation not found"
                );
            }

            if (matches.size() > 1) {
                throw new ResponseStatusException(
                        HttpStatus.CONFLICT,
                        "Operation ID is ambiguous"
                );
            }

            endpoint = matches.get(0);
        }

        RegisteredService service = endpoint.getService();

        if (service == null
                || service.getBaseUrl() == null
                || service.getBaseUrl().isBlank()) {

            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "Registered service has no base URL"
            );
        }

        Map<String, String> pathParams =
                request.pathParams() == null
                        ? Map.of()
                        : request.pathParams();

        validatePathParameters(endpoint, pathParams);

        /*
         * The base URL comes from the registered service,
         * not from caller-supplied execution parameters.
         */
        String baseUrl = service.getBaseUrl()
                .replaceAll("/+$", "");

        // Validate the registered destination before building the URL.
        destinationValidator.validate(baseUrl);

        String encodedPath = encodePath(
                endpoint.getPath(),
                pathParams
        );

        String resolvedUrl = baseUrl + encodedPath;

        if (request.queryParams() != null
                && !request.queryParams().isEmpty()) {

            String queryString = request.queryParams()
                    .entrySet()
                    .stream()
                    .map(entry ->
                            UriUtils.encodeQueryParam(
                                    entry.getKey(),
                                    StandardCharsets.UTF_8
                            )
                                    + "="
                                    + UriUtils.encodeQueryParam(
                                    entry.getValue(),
                                    StandardCharsets.UTF_8
                            )
                    )
                    .collect(Collectors.joining("&"));

            resolvedUrl += "?" + queryString;
        }

        destinationValidator.validate(resolvedUrl);

        return new ResolvedApiTarget(
                endpoint.getId(),
                service.getName(),
                resolvedUrl,
                endpoint.getHttpMethod()
        );
    }

    private String encodePath(
            String path,
            Map<String, String> pathParams
    ) {

        Matcher matcher = PATH_VARIABLE_PATTERN.matcher(path);

        StringBuilder result = new StringBuilder();
        int lastPosition = 0;

        while (matcher.find()) {

            String staticSegment = path.substring(
                    lastPosition,
                    matcher.start()
            );

            result.append(
                    UriUtils.encodePath(
                            staticSegment,
                            StandardCharsets.UTF_8
                    )
            );

            String parameterName = matcher.group(1);
            String parameterValue = pathParams.get(parameterName);

            result.append(
                    UriUtils.encode(
                            parameterValue,
                            StandardCharsets.UTF_8
                    )
            );

            lastPosition = matcher.end();
        }

        result.append(
                UriUtils.encodePath(
                        path.substring(lastPosition),
                        StandardCharsets.UTF_8
                )
        );

        return result.toString();
    }

    private void validatePathParameters(
            EndpointEntity endpoint,
            Map<String, String> suppliedParams
    ) {

        Set<String> expectedParams = new HashSet<>();

        Matcher matcher =
                PATH_VARIABLE_PATTERN.matcher(endpoint.getPath());

        while (matcher.find()) {
            expectedParams.add(matcher.group(1));
        }

        // Check missing parameters.
        for (String expected : expectedParams) {

            if (!suppliedParams.containsKey(expected)
                    || suppliedParams.get(expected) == null) {

                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Missing required path parameter: " + expected
                );
            }
        }

        // Check unexpected parameters.
        for (String supplied : suppliedParams.keySet()) {

            if (!expectedParams.contains(supplied)) {
                throw new ResponseStatusException(
                        HttpStatus.BAD_REQUEST,
                        "Unexpected path parameter: " + supplied
                );
            }
        }
    }
}
