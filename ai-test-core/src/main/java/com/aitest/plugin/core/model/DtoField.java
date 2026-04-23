package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class DtoField {

    private final String name;
    private final String javaType;
    private final boolean required;
    private final List<String> constraints;

    public DtoField(String name, String javaType, boolean required, List<String> constraints) {
        this.name = name;
        this.javaType = javaType;
        this.required = required;
        this.constraints = constraints == null ? Collections.<String>emptyList() : Collections.unmodifiableList(constraints);
    }

    public String getName() {
        return name;
    }

    public String getJavaType() {
        return javaType;
    }

    public boolean isRequired() {
        return required;
    }

    public List<String> getConstraints() {
        return constraints;
    }
}
