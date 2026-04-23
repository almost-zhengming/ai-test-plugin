package com.aitest.plugin.core.jdbc;

import com.aitest.plugin.core.model.DatabaseType;
import com.aitest.plugin.core.model.ForeignKeyReference;
import com.aitest.plugin.core.model.JdbcConnectionTestResult;
import com.aitest.plugin.core.model.ReadonlySqlResult;
import com.aitest.plugin.core.model.SchemaColumn;
import com.aitest.plugin.core.model.SchemaReadResult;
import com.aitest.plugin.core.model.SchemaSnapshot;
import com.aitest.plugin.core.model.TableSchema;
import com.aitest.plugin.core.util.Jsons;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class JdbcJsonCodec {

    private JdbcJsonCodec() {
    }

    public static Map<String, Object> toJsonMap(SchemaReadResult result) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("warnings", new ArrayList<String>(result.getWarnings()));
        map.put("snapshot", result.getSnapshot() == null ? null : toJsonMap(result.getSnapshot()));
        return map;
    }

    public static SchemaReadResult schemaReadResultFromJson(Object json) {
        Map<String, Object> map = Jsons.asObject(json);
        List<String> warnings = toStringList(map.get("warnings"));
        Object snapshotValue = map.get("snapshot");
        return new SchemaReadResult(snapshotValue == null ? null : schemaSnapshotFromJson(snapshotValue), warnings);
    }

    public static Map<String, Object> toJsonMap(JdbcConnectionTestResult result) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("success", Boolean.valueOf(result.isSuccess()));
        map.put("message", result.getMessage());
        return map;
    }

    public static JdbcConnectionTestResult jdbcConnectionTestResultFromJson(Object json) {
        Map<String, Object> map = Jsons.asObject(json);
        Object successValue = map.get("success");
        boolean success = successValue instanceof Boolean && ((Boolean) successValue).booleanValue();
        return new JdbcConnectionTestResult(success, Jsons.asString(map.get("message")));
    }

    public static Map<String, Object> toJsonMap(ReadonlySqlResult result) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("sql", result.getSql());
        map.put("columns", new ArrayList<String>(result.getColumns()));
        map.put("rows", new ArrayList<Map<String, Object>>(result.getRows()));
        map.put("truncated", Boolean.valueOf(result.isTruncated()));
        return map;
    }

    public static ReadonlySqlResult readonlySqlResultFromJson(Object json) {
        Map<String, Object> map = Jsons.asObject(json);
        List<String> columns = toStringList(map.get("columns"));
        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        for (Object row : Jsons.asArray(map.get("rows"))) {
            rows.add(new LinkedHashMap<String, Object>(Jsons.asObject(row)));
        }
        return new ReadonlySqlResult(
            Jsons.asString(map.get("sql")),
            columns,
            rows,
            toBoolean(map.get("truncated"))
        );
    }

    private static Map<String, Object> toJsonMap(SchemaSnapshot snapshot) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("databaseType", snapshot.getDatabaseType() == null ? null : snapshot.getDatabaseType().name());
        map.put("catalogName", snapshot.getCatalogName());
        map.put("schemaName", snapshot.getSchemaName());
        List<Object> tables = new ArrayList<Object>();
        for (TableSchema table : snapshot.getTables()) {
            tables.add(toJsonMap(table));
        }
        map.put("tables", tables);
        return map;
    }

    private static SchemaSnapshot schemaSnapshotFromJson(Object json) {
        Map<String, Object> map = Jsons.asObject(json);
        List<TableSchema> tables = new ArrayList<TableSchema>();
        for (Object table : Jsons.asArray(map.get("tables"))) {
            tables.add(tableSchemaFromJson(table));
        }
        String databaseTypeName = Jsons.asString(map.get("databaseType"));
        DatabaseType databaseType = databaseTypeName.isEmpty() ? DatabaseType.UNKNOWN : DatabaseType.valueOf(databaseTypeName);
        return new SchemaSnapshot(databaseType, nullableString(map.get("catalogName")), nullableString(map.get("schemaName")), tables);
    }

    private static Map<String, Object> toJsonMap(TableSchema table) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("catalogName", table.getCatalogName());
        map.put("schemaName", table.getSchemaName());
        map.put("tableName", table.getTableName());
        List<Object> columns = new ArrayList<Object>();
        for (SchemaColumn column : table.getColumns()) {
            columns.add(toJsonMap(column));
        }
        map.put("columns", columns);
        map.put("primaryKeys", new ArrayList<String>(table.getPrimaryKeys()));
        List<Object> importedKeys = new ArrayList<Object>();
        for (ForeignKeyReference reference : table.getImportedKeys()) {
            importedKeys.add(toJsonMap(reference));
        }
        map.put("importedKeys", importedKeys);
        return map;
    }

    private static TableSchema tableSchemaFromJson(Object json) {
        Map<String, Object> map = Jsons.asObject(json);
        List<SchemaColumn> columns = new ArrayList<SchemaColumn>();
        for (Object column : Jsons.asArray(map.get("columns"))) {
            columns.add(schemaColumnFromJson(column));
        }
        List<ForeignKeyReference> importedKeys = new ArrayList<ForeignKeyReference>();
        for (Object reference : Jsons.asArray(map.get("importedKeys"))) {
            importedKeys.add(foreignKeyReferenceFromJson(reference));
        }
        return new TableSchema(
            nullableString(map.get("catalogName")),
            nullableString(map.get("schemaName")),
            Jsons.asString(map.get("tableName")),
            columns,
            toStringList(map.get("primaryKeys")),
            importedKeys
        );
    }

    private static Map<String, Object> toJsonMap(SchemaColumn column) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("name", column.getName());
        map.put("jdbcType", Integer.valueOf(column.getJdbcType()));
        map.put("databaseTypeName", column.getDatabaseTypeName());
        map.put("nullable", Boolean.valueOf(column.isNullable()));
        map.put("autoIncrement", Boolean.valueOf(column.isAutoIncrement()));
        return map;
    }

    private static SchemaColumn schemaColumnFromJson(Object json) {
        Map<String, Object> map = Jsons.asObject(json);
        return new SchemaColumn(
            Jsons.asString(map.get("name")),
            toInt(map.get("jdbcType")),
            Jsons.asString(map.get("databaseTypeName")),
            toBoolean(map.get("nullable")),
            toBoolean(map.get("autoIncrement"))
        );
    }

    private static Map<String, Object> toJsonMap(ForeignKeyReference reference) {
        Map<String, Object> map = new LinkedHashMap<String, Object>();
        map.put("fkColumnName", reference.getFkColumnName());
        map.put("pkTableName", reference.getPkTableName());
        map.put("pkColumnName", reference.getPkColumnName());
        return map;
    }

    private static ForeignKeyReference foreignKeyReferenceFromJson(Object json) {
        Map<String, Object> map = Jsons.asObject(json);
        return new ForeignKeyReference(
            Jsons.asString(map.get("fkColumnName")),
            Jsons.asString(map.get("pkTableName")),
            Jsons.asString(map.get("pkColumnName"))
        );
    }

    private static List<String> toStringList(Object value) {
        List<String> list = new ArrayList<String>();
        for (Object item : Jsons.asArray(value)) {
            list.add(Jsons.asString(item));
        }
        return list;
    }

    private static boolean toBoolean(Object value) {
        return value instanceof Boolean && ((Boolean) value).booleanValue();
    }

    private static int toInt(Object value) {
        return value instanceof Number ? ((Number) value).intValue() : 0;
    }

    private static String nullableString(Object value) {
        return value == null ? null : Jsons.asString(value);
    }
}
