package com.nexora.nexora.discovery.repository;

import com.nexora.nexora.discovery.entity.ParameterEntity;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.List;

public interface ParameterRepository
        extends JpaRepository<ParameterEntity, Long> {

    List<ParameterEntity> findByEndpoint_Id(Long endpointId);

    List<ParameterEntity> findByEndpoint_IdAndLocationIgnoreCase(
            Long endpointId,
            String location
    );
}