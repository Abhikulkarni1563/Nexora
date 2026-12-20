package com.nexora.nexora.discovery.service;

import com.nexora.nexora.discovery.dto.EndpointResponse;
import com.nexora.nexora.discovery.dto.ParameterResponse;
import com.nexora.nexora.discovery.dto.ServiceResponse;
import com.nexora.nexora.discovery.entity.EndpointEntity;
import com.nexora.nexora.discovery.entity.ParameterEntity;
import com.nexora.nexora.discovery.entity.RegisteredService;
import com.nexora.nexora.discovery.repository.EndpointRepository;
import com.nexora.nexora.discovery.repository.ParameterRepository;
import com.nexora.nexora.discovery.repository.RegisteredServiceRepository;
import jakarta.websocket.server.ServerEndpoint;
import lombok.RequiredArgsConstructor;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.data.jpa.domain.Specification;

import jakarta.persistence.criteria.Predicate;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class RegistryQueryService {

    private final RegisteredServiceRepository serviceRepository;
    private final EndpointRepository endpointRepository;
    private final ParameterRepository parameterRepository;

    public List<ServiceResponse> getAllServices() {

        return serviceRepository.findAll()
                .stream()
                .map(this::mapService)
                .toList();
    }

    public ServiceResponse getServiceById(Long serviceId) {

        RegisteredService service = serviceRepository.findById(serviceId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Service not found with ID: " + serviceId
                ));

        return mapService(service);
    }

    public List<EndpointResponse> getEndpointsByServiceId(Long serviceId) {

        if (!serviceRepository.existsById(serviceId)) {
            throw new ResponseStatusException(
                    HttpStatus.NOT_FOUND,
                    "Service not found with ID: " + serviceId
            );
        }

        return endpointRepository.findByService_Id(serviceId)
                .stream()
                .map(this::mapEndpoint)
                .toList();
    }

    public EndpointResponse getEndpointById(Long endpointId) {

        EndpointEntity endpoint = endpointRepository.findById(endpointId)
                .orElseThrow(() -> new ResponseStatusException(
                        HttpStatus.NOT_FOUND,
                        "Endpoint not found with ID: " + endpointId
                ));

        return mapEndpoint(endpoint);
    }

    private ServiceResponse mapService(RegisteredService service) {

        return new ServiceResponse(
                service.getId(),
                service.getName(),
                service.getVersion(),
                service.getDescription(),
                service.getSourceSpecUrl(),
                service.getEndpoints().size()
        );
    }

    private EndpointResponse mapEndpoint(EndpointEntity endpoint) {

        List<ParameterResponse> parameters =
                parameterRepository.findByEndpoint_Id(endpoint.getId())
                        .stream()
                        .map(this::mapParameter)
                        .toList();

        return new EndpointResponse(
                endpoint.getId(),
                endpoint.getPath(),
                endpoint.getHttpMethod(),
                endpoint.getOperationId(),
                endpoint.getSummary(),
                endpoint.getDescription(),
                parameters,
                endpoint.getRequestSchemas(),
                endpoint.getResponseSchemas()
        );
    }

    private ParameterResponse mapParameter(ParameterEntity parameter) {

        return new ParameterResponse(
                parameter.getId(),
                parameter.getName(),
                parameter.getLocation(),
                parameter.getType(),
                parameter.getFormat(),
                parameter.getDescription(),
                parameter.isRequired()
        );
    }

    public List<EndpointResponse> searchEndpoints(
            String keyword,
            String httpMethod,
            Long serviceId
    ) {

        Specification<EndpointEntity> specification = (root, query, cb) -> {

            List<jakarta.persistence.criteria.Predicate> predicates =
                    new ArrayList<>();

            // 1. Keyword filter: path or operation ID
            if (keyword != null && !keyword.isBlank()) {

                String searchPattern =
                        "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";

                Predicate pathPredicate = cb.like(
                        cb.lower(root.get("path")),
                        searchPattern
                );

                Predicate operationPredicate = cb.like(
                        cb.lower(root.get("operationId")),
                        searchPattern
                );

                predicates.add(
                        cb.or(pathPredicate, operationPredicate)
                );
            }

            // 2. HTTP method filter
            if (httpMethod != null && !httpMethod.isBlank()) {

                predicates.add(
                        cb.equal(
                                cb.upper(root.get("httpMethod")),
                                httpMethod.trim().toUpperCase(Locale.ROOT)
                        )
                );
            }

            // 3. Service ID filter
            if (serviceId != null) {

                predicates.add(
                        cb.equal(
                                root.get("service").get("id"),
                                serviceId
                        )
                );
            }

            query.distinct(true);

            return cb.and(
                    predicates.toArray(
                            new jakarta.persistence.criteria.Predicate[0]
                    )
            );
        };

        return endpointRepository.findAll(specification)
                .stream()
                .map(this::mapEndpoint)
                .toList();
    }
}
