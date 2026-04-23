package com.aitest.plugin.core.parser;

import com.aitest.plugin.core.model.DatabaseType;
import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.ForeignKeyReference;
import com.aitest.plugin.core.model.SchemaColumn;
import com.aitest.plugin.core.model.SchemaReadResult;
import com.aitest.plugin.core.model.SchemaSnapshot;
import com.aitest.plugin.core.model.TableSchema;
import com.aitest.plugin.core.jdbc.JdbcConnectionSupport;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class JdbcSchemaReader {

    public SchemaReadResult read(DatasourceConfig datasourceConfig) {
        List<String> warnings = new ArrayList<String>();
        if (datasourceConfig == null) {
            warnings.add("Datasource config is missing");
            return new SchemaReadResult(null, warnings);
        }
        if (!datasourceConfig.isComplete()) {
            warnings.add("Datasource config is incomplete: " + datasourceConfig.getSourceFile() + " [" + datasourceConfig.getProfile() + "]");
            return new SchemaReadResult(null, warnings);
        }
        DatasourceConfig effectiveConfig = JdbcConnectionSupport.normalizeDatasourceConfig(datasourceConfig);

        if (!isEmpty(effectiveConfig.getDriverClassName())) {
            try {
                Class.forName(effectiveConfig.getDriverClassName());
            } catch (ClassNotFoundException ex) {
                warnings.add("JDBC driver class not found: " + effectiveConfig.getDriverClassName());
                return new SchemaReadResult(null, warnings);
            }
        }

        Connection connection = null;
        try {
            connection = JdbcConnectionSupport.openConnection(effectiveConfig);
            try {
                connection.setReadOnly(true);
            } catch (SQLException ex) {
                warnings.add("Unable to set connection readOnly=true: " + ex.getMessage());
            }

            DatabaseMetaData metaData = connection.getMetaData();
            DatabaseType databaseType = resolveDatabaseType(effectiveConfig.getUrl(), metaData);
            DatabaseContext context = determineContext(databaseType, effectiveConfig.getUrl(), connection);
            List<TableSchema> tables = loadTables(metaData, context, databaseType, warnings);
            if (tables.isEmpty()) {
                warnings.add("No tables found for catalog=" + valueOrWildcard(context.catalogName)
                    + " schema=" + valueOrWildcard(context.schemaName));
            }

            return new SchemaReadResult(
                new SchemaSnapshot(databaseType, context.catalogName, context.schemaName, tables),
                warnings
            );
        } catch (SQLException ex) {
            warnings.add("Failed to read schema metadata: " + ex.getMessage());
            return new SchemaReadResult(null, warnings);
        } finally {
            if (connection != null) {
                try {
                    connection.close();
                } catch (SQLException ignore) {
                }
            }
        }
    }

    private DatabaseType resolveDatabaseType(String url, DatabaseMetaData metaData) throws SQLException {
        DatabaseType fromUrl = DatabaseType.fromUrl(url);
        return fromUrl != DatabaseType.UNKNOWN ? fromUrl : DatabaseType.fromProductName(metaData.getDatabaseProductName());
    }

    private DatabaseContext determineContext(DatabaseType databaseType, String jdbcUrl, Connection connection) throws SQLException {
        String catalogName = parseDatabaseName(jdbcUrl);
        if (isEmpty(catalogName)) {
            catalogName = connection.getCatalog();
        }

        String schemaName = null;
        if (databaseType == DatabaseType.POSTGRESQL) {
            schemaName = firstNonEmpty(parseQueryParameter(jdbcUrl, "currentSchema"), connection.getSchema(), "public");
        }

        if (databaseType == DatabaseType.MYSQL) {
            schemaName = null;
        }
        return new DatabaseContext(catalogName, schemaName);
    }

    private List<TableSchema> loadTables(DatabaseMetaData metaData,
                                         DatabaseContext context,
                                         DatabaseType databaseType,
                                         List<String> warnings) throws SQLException {
        List<TableSchema> tables = queryTables(metaData, context.catalogName, context.schemaName);
        if (!tables.isEmpty()) {
            return tables;
        }

        if (databaseType == DatabaseType.POSTGRESQL) {
            List<TableSchema> fallbackTables = new ArrayList<TableSchema>();
            Set<String> seen = new LinkedHashSet<String>();
            for (String schemaName : loadCandidateSchemas(metaData)) {
                if (schemaName.equals(context.schemaName)) {
                    continue;
                }
                for (TableSchema table : queryTables(metaData, context.catalogName, schemaName)) {
                    String uniqueKey = valueOrWildcard(table.getCatalogName()) + "|" + valueOrWildcard(table.getSchemaName()) + "|" + table.getTableName();
                    if (seen.add(uniqueKey)) {
                        fallbackTables.add(table);
                    }
                }
            }
            if (!fallbackTables.isEmpty()) {
                warnings.add("Primary schema " + valueOrWildcard(context.schemaName) + " had no tables; used fallback schema scan");
                return fallbackTables;
            }
        }

        if (!isEmpty(context.catalogName)) {
            tables = queryTables(metaData, context.catalogName, null);
            if (!tables.isEmpty()) {
                return tables;
            }
        }

        if (!isEmpty(context.schemaName)) {
            tables = queryTables(metaData, null, context.schemaName);
            if (!tables.isEmpty()) {
                return tables;
            }
        }

        return queryTables(metaData, null, null);
    }

    private List<String> loadCandidateSchemas(DatabaseMetaData metaData) throws SQLException {
        ResultSet schemasResultSet = metaData.getSchemas();
        try {
            List<String> schemas = new ArrayList<String>();
            while (schemasResultSet.next()) {
                String schemaName = schemasResultSet.getString("TABLE_SCHEM");
                if (isEmpty(schemaName) || isSystemSchema(schemaName) || schemas.contains(schemaName)) {
                    continue;
                }
                schemas.add(schemaName);
            }
            return schemas;
        } finally {
            schemasResultSet.close();
        }
    }

    private List<TableSchema> queryTables(DatabaseMetaData metaData, String catalogName, String schemaName) throws SQLException {
        ResultSet tablesResultSet = metaData.getTables(catalogName, schemaName, "%", new String[] {"TABLE"});
        try {
            List<TableSchema> tables = new ArrayList<TableSchema>();
            Set<String> seen = new LinkedHashSet<String>();
            while (tablesResultSet.next()) {
                String currentCatalog = tablesResultSet.getString("TABLE_CAT");
                String currentSchema = tablesResultSet.getString("TABLE_SCHEM");
                String tableName = tablesResultSet.getString("TABLE_NAME");
                String uniqueKey = valueOrWildcard(currentCatalog) + "|" + valueOrWildcard(currentSchema) + "|" + tableName;
                if (!seen.add(uniqueKey)) {
                    continue;
                }
                tables.add(new TableSchema(
                    currentCatalog,
                    currentSchema,
                    tableName,
                    loadColumns(metaData, currentCatalog, currentSchema, tableName),
                    loadPrimaryKeys(metaData, currentCatalog, currentSchema, tableName),
                    loadImportedKeys(metaData, currentCatalog, currentSchema, tableName)
                ));
            }
            return tables;
        } finally {
            tablesResultSet.close();
        }
    }

    private List<SchemaColumn> loadColumns(DatabaseMetaData metaData,
                                           String catalogName,
                                           String schemaName,
                                           String tableName) throws SQLException {
        ResultSet columnsResultSet = metaData.getColumns(catalogName, schemaName, tableName, "%");
        try {
            List<SchemaColumn> columns = new ArrayList<SchemaColumn>();
            while (columnsResultSet.next()) {
                boolean nullable = columnsResultSet.getInt("NULLABLE") == DatabaseMetaData.columnNullable;
                String autoIncrementValue = safeGetString(columnsResultSet, "IS_AUTOINCREMENT");
                columns.add(new SchemaColumn(
                    columnsResultSet.getString("COLUMN_NAME"),
                    columnsResultSet.getInt("DATA_TYPE"),
                    columnsResultSet.getString("TYPE_NAME"),
                    nullable,
                    "YES".equalsIgnoreCase(autoIncrementValue)
                ));
            }
            return columns;
        } finally {
            columnsResultSet.close();
        }
    }

    private List<String> loadPrimaryKeys(DatabaseMetaData metaData,
                                         String catalogName,
                                         String schemaName,
                                         String tableName) throws SQLException {
        ResultSet primaryKeysResultSet = metaData.getPrimaryKeys(catalogName, schemaName, tableName);
        try {
            Map<Short, String> primaryKeys = new LinkedHashMap<Short, String>();
            while (primaryKeysResultSet.next()) {
                short sequence = primaryKeysResultSet.getShort("KEY_SEQ");
                primaryKeys.put(sequence, primaryKeysResultSet.getString("COLUMN_NAME"));
            }
            return new ArrayList<String>(primaryKeys.values());
        } finally {
            primaryKeysResultSet.close();
        }
    }

    private List<ForeignKeyReference> loadImportedKeys(DatabaseMetaData metaData,
                                                       String catalogName,
                                                       String schemaName,
                                                       String tableName) throws SQLException {
        ResultSet importedKeysResultSet = metaData.getImportedKeys(catalogName, schemaName, tableName);
        try {
            List<ForeignKeyReference> importedKeys = new ArrayList<ForeignKeyReference>();
            while (importedKeysResultSet.next()) {
                importedKeys.add(new ForeignKeyReference(
                    importedKeysResultSet.getString("FKCOLUMN_NAME"),
                    importedKeysResultSet.getString("PKTABLE_NAME"),
                    importedKeysResultSet.getString("PKCOLUMN_NAME")
                ));
            }
            return importedKeys;
        } finally {
            importedKeysResultSet.close();
        }
    }

    private String parseDatabaseName(String jdbcUrl) {
        if (jdbcUrl == null) {
            return "";
        }
        Matcher matcher = Pattern.compile("^jdbc:[a-zA-Z0-9]+://[^/]+/([^?;]+).*$").matcher(jdbcUrl);
        return matcher.matches() ? matcher.group(1) : "";
    }

    private String parseQueryParameter(String jdbcUrl, String key) {
        if (jdbcUrl == null || jdbcUrl.indexOf('?') < 0) {
            return "";
        }
        String query = jdbcUrl.substring(jdbcUrl.indexOf('?') + 1);
        String[] parts = query.split("&");
        for (String part : parts) {
            int separator = part.indexOf('=');
            if (separator < 0) {
                continue;
            }
            String currentKey = part.substring(0, separator);
            String currentValue = part.substring(separator + 1);
            if (key.equals(currentKey)) {
                return currentValue;
            }
        }
        return "";
    }

    private String safeGetString(ResultSet resultSet, String columnName) {
        try {
            return resultSet.getString(columnName);
        } catch (SQLException ex) {
            return "";
        }
    }

    private boolean isSystemSchema(String schemaName) {
        return "information_schema".equalsIgnoreCase(schemaName)
            || schemaName.toLowerCase().startsWith("pg_");
    }

    private String firstNonEmpty(String first, String second, String third) {
        if (!isEmpty(first)) {
            return first;
        }
        if (!isEmpty(second)) {
            return second;
        }
        return third;
    }

    private String valueOrWildcard(String value) {
        return isEmpty(value) ? "*" : value;
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static final class DatabaseContext {
        private final String catalogName;
        private final String schemaName;

        private DatabaseContext(String catalogName, String schemaName) {
            this.catalogName = catalogName;
            this.schemaName = schemaName;
        }
    }
}
