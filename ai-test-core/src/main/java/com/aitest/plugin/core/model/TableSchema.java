package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class TableSchema {

    private final String catalogName;
    private final String schemaName;
    private final String tableName;
    private final List<SchemaColumn> columns;
    private final List<String> primaryKeys;
    private final List<ForeignKeyReference> importedKeys;

    public TableSchema(String catalogName,
                       String schemaName,
                       String tableName,
                       List<SchemaColumn> columns,
                       List<String> primaryKeys,
                       List<ForeignKeyReference> importedKeys) {
        this.catalogName = catalogName;
        this.schemaName = schemaName;
        this.tableName = tableName;
        this.columns = columns == null ? Collections.<SchemaColumn>emptyList() : Collections.unmodifiableList(columns);
        this.primaryKeys = primaryKeys == null ? Collections.<String>emptyList() : Collections.unmodifiableList(primaryKeys);
        this.importedKeys = importedKeys == null ? Collections.<ForeignKeyReference>emptyList() : Collections.unmodifiableList(importedKeys);
    }

    public String getCatalogName() {
        return catalogName;
    }

    public String getSchemaName() {
        return schemaName;
    }

    public String getTableName() {
        return tableName;
    }

    public List<SchemaColumn> getColumns() {
        return columns;
    }

    public List<String> getPrimaryKeys() {
        return primaryKeys;
    }

    public List<ForeignKeyReference> getImportedKeys() {
        return importedKeys;
    }
}
