
package com.nexora.nexora.discovery.dto;

import lombok.Getter;
import lombok.Setter;

import java.util.List;
import java.util.Map;

@Getter
@Setter
public class NormalizedSchema {

    private String type;
    private String format;
    private String description;

    private boolean required;

    private Map<String, NormalizedSchema> properties;

    private NormalizedSchema items;

    private List<String> enumValues;

    private String referenceName;
}
