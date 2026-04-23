package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class FieldCompletionSuggestion {

    private final String dtoClassName;
    private final String fieldName;
    private final String javaType;
    private final FieldCompletionKind kind;
    private final String targetTableName;
    private final String keyColumnName;
    private final String displayColumnName;
    private final int confidenceScore;
    private final List<String> reasons;

    public FieldCompletionSuggestion(String dtoClassName,
                                     String fieldName,
                                     String javaType,
                                     FieldCompletionKind kind,
                                     String targetTableName,
                                     String keyColumnName,
                                     String displayColumnName,
                                     int confidenceScore,
                                     List<String> reasons) {
        this.dtoClassName = dtoClassName;
        this.fieldName = fieldName;
        this.javaType = javaType;
        this.kind = kind;
        this.targetTableName = targetTableName;
        this.keyColumnName = keyColumnName;
        this.displayColumnName = displayColumnName;
        this.confidenceScore = confidenceScore;
        this.reasons = reasons == null ? Collections.<String>emptyList() : Collections.unmodifiableList(reasons);
    }

    public String getDtoClassName() {
        return dtoClassName;
    }

    public String getFieldName() {
        return fieldName;
    }

    public String getJavaType() {
        return javaType;
    }

    public FieldCompletionKind getKind() {
        return kind;
    }

    public String getTargetTableName() {
        return targetTableName;
    }

    public String getKeyColumnName() {
        return keyColumnName;
    }

    public String getDisplayColumnName() {
        return displayColumnName;
    }

    public int getConfidenceScore() {
        return confidenceScore;
    }

    public List<String> getReasons() {
        return reasons;
    }
}
