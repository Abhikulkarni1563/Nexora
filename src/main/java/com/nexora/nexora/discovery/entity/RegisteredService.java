package com.nexora.nexora.discovery.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.util.ArrayList;
import java.util.List;

@Entity
@Table(
        name = "registered_services",
        uniqueConstraints = {
                @UniqueConstraint(
                        name = "uk_service_spec_url",
                        columnNames = "source_spec_url"
                )
        }
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class RegisteredService {
    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @Column(nullable = false)
    private String name;

    private String version;

    @Column(length = 2000)
    private String description;

    @Column(name = "source_spec_url", nullable = false
    ,unique = true, length = 2000)
    private String sourceSpecUrl;

    @Column(name = "base_url", length = 2000)
    private String baseUrl;

    @OneToMany(
            mappedBy = "service",
            cascade = CascadeType.ALL,
            orphanRemoval = true
    )
    private List<EndpointEntity> endpoints = new ArrayList<>();

    public void addEndpoint(EndpointEntity endpoint) {
        endpoints.add(endpoint);
        endpoint.setService(this);
    }

    public void removeEndpoint(EndpointEntity endpoint) {
        endpoints.remove(endpoint);
        endpoint.setService(null);
    }
}
