package com.nexora.nexora.discovery.entity;

import jakarta.persistence.*;
import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "api_parameters"
)
@Getter
@Setter
@NoArgsConstructor
@AllArgsConstructor
public class ParameterEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "endpoint_id", nullable = false)
    private EndpointEntity endpoint;

    @Column(name = "name",
    length = 2000)
    private String name;

    @Column(name = "location",
    length = 2000, nullable = false)
    private String location;

    private String type;

    private String format;

    private String description;

    @Column(nullable = false)
    private boolean required;
}
