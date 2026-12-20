package com.nexora.nexora.discovery.repository;

import com.nexora.nexora.discovery.entity.EndpointEntity;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;

public interface EndpointRepository
        extends JpaRepository<EndpointEntity, Long>, JpaSpecificationExecutor<EndpointEntity>
{
    List<EndpointEntity> findAllByService_IdAndOperationIdIgnoreCase(
            Long serviceId,
            String operationId
    );
    List<EndpointEntity> findByService_Id(Long serviceId);

    Optional<EndpointEntity> findByService_IdAndPathAndHttpMethod(
            Long serviceId,
            String path,
            String httpMethod
    );

    boolean existsByService_IdAndPathAndHttpMethod(
            Long serviceId,
            String path,
            String httpMethod
    );
}