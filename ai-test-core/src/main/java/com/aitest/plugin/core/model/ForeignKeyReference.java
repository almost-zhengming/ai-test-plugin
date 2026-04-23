package com.aitest.plugin.core.model;

public final class ForeignKeyReference {

    private final String fkColumnName;
    private final String pkTableName;
    private final String pkColumnName;

    public ForeignKeyReference(String fkColumnName, String pkTableName, String pkColumnName) {
        this.fkColumnName = fkColumnName;
        this.pkTableName = pkTableName;
        this.pkColumnName = pkColumnName;
    }

    public String getFkColumnName() {
        return fkColumnName;
    }

    public String getPkTableName() {
        return pkTableName;
    }

    public String getPkColumnName() {
        return pkColumnName;
    }
}
