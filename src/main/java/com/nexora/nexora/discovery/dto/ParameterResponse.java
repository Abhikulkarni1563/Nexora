package com.nexora.nexora.discovery.dto;

public record ParameterResponse(
        Long id,
        String name,
        String location,
        String type,
        String format,
        String description,
        boolean required
) {}