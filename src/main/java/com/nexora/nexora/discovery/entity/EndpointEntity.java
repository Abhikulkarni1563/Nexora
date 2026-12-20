package com.nexora.nexora.discovery.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;
import java.util.Map;
import org.hibernate.annotations.JdbcTypeCode;
import org.hibernate.type.SqlTypes;

import java.sql.SQLType;
import java.util.ArrayList;
import java.util.List;

@Entity
@Table(
        name = "api_endpoints",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_service_endpoint_method",
                        columnNames = {"service_id", "path", "http_method"}
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class EndpointEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "service_id", nullable = false)
    private RegisteredService service;

    @Column(nullable = false, length = 1000)
    private String path;

    @Column(name = "http_method", nullable = false, length = 10)
    private String httpMethod;

    private String operationId;

    @Column(length = 1000)
    private String summary;

    @Column(columnDefinition = "TEXT")
    private String description;

    @OneToMany(cascade = CascadeType.ALL,
            mappedBy = "endpoint",
            orphanRemoval = true)
    private List<ParameterEntity> parameters = new ArrayList<>();

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "request_schemas", columnDefinition = "jsonb")
    private Map<String, Object> requestSchemas;

    @JdbcTypeCode(SqlTypes.JSON)
    @Column(name = "response_schemas", columnDefinition = "jsonb")
    private Map<String, Object> responseSchemas;

    public void addParameter(ParameterEntity parameter){
        parameters.add(parameter);
        parameter.setEndpoint(this);
    }

    public void removeParameter(ParameterEntity parameter){
        parameters.remove(parameter);
        parameter.setEndpoint(null);
    }

}
