package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class SchemaSnapshot {

    private final DatabaseType databaseType;
    private final String catalogName;
    private final String schemaName;
    private final List<TableSchema> tables;

    public SchemaSnapshot(DatabaseType databaseType, String catalogName, String schemaName, List<TableSchema> tables) {
        this.databaseType = databaseType;
        this.catalogName = catalogName;
        this.schemaName = schemaName;
        this.tables = tables == null ? Collections.<TableSchema>emptyList() : Collections.unmodifiableList(tables);
    }

    public DatabaseType getDatabaseType() {
        return databaseType;
    }

    public String getCatalogName() {
        return catalogName;
    }

    public String getSchemaName() {
        return schemaName;
    }

    public List<TableSchema> getTables() {
        return tables;
    }
}
