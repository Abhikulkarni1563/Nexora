package com.nexora.nexora.discovery.dto;

import lombok.AllArgsConstructor;
import lombok.Getter;
import lombok.Setter;
import org.springframework.stereotype.Component;

@AllArgsConstructor
@Getter
@Setter
public class ApiParameter {

    private String name;
    private String location;
    private String type;
    private String format;
    private boolean required;
    private String description;

}
