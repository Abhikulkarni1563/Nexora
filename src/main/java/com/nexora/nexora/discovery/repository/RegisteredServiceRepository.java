package com.nexora.nexora.discovery.repository;

import com.nexora.nexora.discovery.entity.RegisteredService;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface RegisteredServiceRepository
        extends JpaRepository<RegisteredService, Long> {

    Optional<RegisteredService> findBySourceSpecUrl(String sourceSpecUrl);

    boolean existsBySourceSpecUrl(String sourceSpecUrl);
}