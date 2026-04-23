package com.aitest.plugin.core.model;

public final class EndpointParameter {

    private final String name;
    private final String javaType;
    private final ParameterLocation location;
    private final boolean required;

    public EndpointParameter(String name, String javaType, ParameterLocation location, boolean required) {
        this.name = name;
        this.javaType = javaType;
        this.location = location;
        this.required = required;
    }

    public String getName() {
        return name;
    }

    public String getJavaType() {
        return javaType;
    }

    public ParameterLocation getLocation() {
        return location;
    }

    public boolean isRequired() {
        return required;
    }
}
