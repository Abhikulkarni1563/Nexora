
package com.nexora.nexora.discovery.dto;

public record ImportResult(
        Long serviceId,
        String serviceName,
        int endpointCount
) {
}
