package com.aitest.plugin.core.model;

public final class SchemaColumn {

    private final String name;
    private final int jdbcType;
    private final String databaseTypeName;
    private final boolean nullable;
    private final boolean autoIncrement;

    public SchemaColumn(String name, int jdbcType, String databaseTypeName, boolean nullable, boolean autoIncrement) {
        this.name = name;
        this.jdbcType = jdbcType;
        this.databaseTypeName = databaseTypeName;
        this.nullable = nullable;
        this.autoIncrement = autoIncrement;
    }

    public String getName() {
        return name;
    }

    public int getJdbcType() {
        return jdbcType;
    }

    public String getDatabaseTypeName() {
        return databaseTypeName;
    }

    public boolean isNullable() {
        return nullable;
    }

    public boolean isAutoIncrement() {
        return autoIncrement;
    }
}
