package com.aitest.plugin.core.parser;

final class JavaAnnotation {

    private final String name;
    private final String attributes;

    JavaAnnotation(String name, String attributes) {
        this.name = name;
        this.attributes = attributes == null ? "" : attributes.trim();
    }

    String getName() {
        return name;
    }

    String getAttributes() {
        return attributes;
    }
}
