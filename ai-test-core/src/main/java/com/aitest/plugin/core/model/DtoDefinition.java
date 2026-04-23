package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class DtoDefinition {

    private final String className;
    private final String sourceFile;
    private final List<DtoField> fields;

    public DtoDefinition(String className, String sourceFile, List<DtoField> fields) {
        this.className = className;
        this.sourceFile = sourceFile;
        this.fields = fields == null ? Collections.<DtoField>emptyList() : Collections.unmodifiableList(fields);
    }

    public String getClassName() {
        return className;
    }

    public String getSourceFile() {
        return sourceFile;
    }

    public List<DtoField> getFields() {
        return fields;
    }
}
