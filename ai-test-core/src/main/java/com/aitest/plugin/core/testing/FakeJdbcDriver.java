package com.aitest.plugin.core.testing;

import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.Driver;
import java.sql.DriverManager;
import java.sql.DriverPropertyInfo;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.sql.Types;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.logging.Logger;

public final class FakeJdbcDriver implements Driver {

    static {
        try {
            DriverManager.registerDriver(new FakeJdbcDriver());
        } catch (SQLException ex) {
            throw new ExceptionInInitializerError(ex);
        }
    }

    @Override
    public Connection connect(String url, Properties info) throws SQLException {
        if (!acceptsURL(url)) {
            return null;
        }
        FakeDatabase database = FakeDatabase.forUrl(url);
        InvocationHandler handler = new ConnectionHandler(database);
        return (Connection) Proxy.newProxyInstance(
            FakeJdbcDriver.class.getClassLoader(),
            new Class<?>[] {Connection.class},
            handler
        );
    }

    @Override
    public boolean acceptsURL(String url) {
        return url != null
            && (url.startsWith("jdbc:mysql://fake-host/") || url.startsWith("jdbc:postgresql://fake-host/"));
    }

    @Override
    public DriverPropertyInfo[] getPropertyInfo(String url, Properties info) {
        return new DriverPropertyInfo[0];
    }

    @Override
    public int getMajorVersion() {
        return 1;
    }

    @Override
    public int getMinorVersion() {
        return 0;
    }

    @Override
    public boolean jdbcCompliant() {
        return false;
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        throw new SQLFeatureNotSupportedException();
    }

    private static final class ConnectionHandler implements InvocationHandler {
        private final FakeDatabase database;
        private boolean closed;
        private boolean readOnly;

        private ConnectionHandler(FakeDatabase database) {
            this.database = database;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if ("getMetaData".equals(name)) {
                return database.createMetadataProxy();
            }
            if ("setReadOnly".equals(name)) {
                this.readOnly = args != null && args.length == 1 && Boolean.TRUE.equals(args[0]);
                return null;
            }
            if ("isReadOnly".equals(name)) {
                return readOnly;
            }
            if ("getCatalog".equals(name)) {
                return database.catalogName;
            }
            if ("getSchema".equals(name)) {
                return database.schemaName;
            }
            if ("close".equals(name)) {
                closed = true;
                return null;
            }
            if ("isClosed".equals(name)) {
                return closed;
            }
            if ("unwrap".equals(name)) {
                return null;
            }
            if ("isWrapperFor".equals(name)) {
                return false;
            }
            return defaultValue(method.getReturnType());
        }
    }

    private static final class DatabaseMetaDataHandler implements InvocationHandler {
        private final FakeDatabase database;

        private DatabaseMetaDataHandler(FakeDatabase database) {
            this.database = database;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) throws Throwable {
            String name = method.getName();
            if ("getDatabaseProductName".equals(name)) {
                return database.productName;
            }
            if ("getURL".equals(name)) {
                return database.url;
            }
            if ("getTables".equals(name)) {
                return toResultSet(database.tableRows(asString(args, 0), asString(args, 1), asString(args, 2)));
            }
            if ("getColumns".equals(name)) {
                return toResultSet(database.columnRows(asString(args, 0), asString(args, 1), asString(args, 2)));
            }
            if ("getPrimaryKeys".equals(name)) {
                return toResultSet(database.primaryKeyRows(asString(args, 0), asString(args, 1), asString(args, 2)));
            }
            if ("getImportedKeys".equals(name)) {
                return toResultSet(database.importedKeyRows(asString(args, 0), asString(args, 1), asString(args, 2)));
            }
            if ("getSchemas".equals(name)) {
                return toResultSet(database.schemaRows());
            }
            return defaultValue(method.getReturnType());
        }
    }

    private static final class ResultSetHandler implements InvocationHandler {
        private final List<Map<String, Object>> rows;
        private int index = -1;

        private ResultSetHandler(List<Map<String, Object>> rows) {
            this.rows = rows;
        }

        @Override
        public Object invoke(Object proxy, Method method, Object[] args) {
            String name = method.getName();
            if ("next".equals(name)) {
                index++;
                return index < rows.size();
            }
            if ("getString".equals(name)) {
                Object value = currentRow().get(args[0].toString());
                return value == null ? null : String.valueOf(value);
            }
            if ("getInt".equals(name)) {
                Object value = currentRow().get(args[0].toString());
                return value instanceof Number ? ((Number) value).intValue() : 0;
            }
            if ("getShort".equals(name)) {
                Object value = currentRow().get(args[0].toString());
                return value instanceof Number ? ((Number) value).shortValue() : (short) 0;
            }
            if ("close".equals(name)) {
                return null;
            }
            if ("wasNull".equals(name)) {
                return false;
            }
            return defaultValue(method.getReturnType());
        }

        private Map<String, Object> currentRow() {
            if (index < 0 || index >= rows.size()) {
                return Collections.emptyMap();
            }
            return rows.get(index);
        }
    }

    private static ResultSet toResultSet(List<Map<String, Object>> rows) {
        return (ResultSet) Proxy.newProxyInstance(
            FakeJdbcDriver.class.getClassLoader(),
            new Class<?>[] {ResultSet.class},
            new ResultSetHandler(rows)
        );
    }

    private static Object defaultValue(Class<?> type) {
        if (type == null || !type.isPrimitive()) {
            return null;
        }
        if (type == boolean.class) {
            return false;
        }
        if (type == int.class) {
            return 0;
        }
        if (type == long.class) {
            return 0L;
        }
        if (type == short.class) {
            return (short) 0;
        }
        if (type == byte.class) {
            return (byte) 0;
        }
        if (type == float.class) {
            return 0f;
        }
        if (type == double.class) {
            return 0d;
        }
        if (type == char.class) {
            return '\0';
        }
        return null;
    }

    private static String asString(Object[] args, int index) {
        if (args == null || index >= args.length || args[index] == null) {
            return null;
        }
        return String.valueOf(args[index]);
    }

    private static final class FakeDatabase {
        private final String url;
        private final String productName;
        private final String catalogName;
        private final String schemaName;
        private final List<FakeTable> tables;

        private FakeDatabase(String url, String productName, String catalogName, String schemaName, List<FakeTable> tables) {
            this.url = url;
            this.productName = productName;
            this.catalogName = catalogName;
            this.schemaName = schemaName;
            this.tables = tables;
        }

        private DatabaseMetaData createMetadataProxy() {
            return (DatabaseMetaData) Proxy.newProxyInstance(
                FakeJdbcDriver.class.getClassLoader(),
                new Class<?>[] {DatabaseMetaData.class},
                new DatabaseMetaDataHandler(this)
            );
        }

        private List<Map<String, Object>> tableRows(String catalog, String schema, String tablePattern) {
            List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
            for (FakeTable table : tables) {
                if (!matches(catalog, table.catalogName) || !matches(schema, table.schemaName) || !matchesPattern(tablePattern, table.tableName)) {
                    continue;
                }
                rows.add(row(
                    "TABLE_CAT", table.catalogName,
                    "TABLE_SCHEM", table.schemaName,
                    "TABLE_NAME", table.tableName
                ));
            }
            return rows;
        }

        private List<Map<String, Object>> columnRows(String catalog, String schema, String tableName) {
            FakeTable table = findTable(catalog, schema, tableName);
            if (table == null) {
                return Collections.emptyList();
            }
            List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
            for (FakeColumn column : table.columns) {
                rows.add(row(
                    "COLUMN_NAME", column.columnName,
                    "DATA_TYPE", column.jdbcType,
                    "TYPE_NAME", column.typeName,
                    "NULLABLE", column.nullable ? DatabaseMetaData.columnNullable : DatabaseMetaData.columnNoNulls,
                    "IS_AUTOINCREMENT", column.autoIncrement ? "YES" : "NO"
                ));
            }
            return rows;
        }

        private List<Map<String, Object>> primaryKeyRows(String catalog, String schema, String tableName) {
            FakeTable table = findTable(catalog, schema, tableName);
            if (table == null) {
                return Collections.emptyList();
            }
            List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
            short sequence = 1;
            for (String primaryKey : table.primaryKeys) {
                rows.add(row(
                    "COLUMN_NAME", primaryKey,
                    "KEY_SEQ", sequence++
                ));
            }
            return rows;
        }

        private List<Map<String, Object>> importedKeyRows(String catalog, String schema, String tableName) {
            FakeTable table = findTable(catalog, schema, tableName);
            if (table == null) {
                return Collections.emptyList();
            }
            List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
            for (FakeImportedKey importedKey : table.importedKeys) {
                rows.add(row(
                    "FKCOLUMN_NAME", importedKey.fkColumnName,
                    "PKTABLE_NAME", importedKey.pkTableName,
                    "PKCOLUMN_NAME", importedKey.pkColumnName
                ));
            }
            return rows;
        }

        private List<Map<String, Object>> schemaRows() {
            List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
            List<String> seen = new ArrayList<String>();
            for (FakeTable table : tables) {
                if (table.schemaName == null || seen.contains(table.schemaName)) {
                    continue;
                }
                seen.add(table.schemaName);
                rows.add(row("TABLE_SCHEM", table.schemaName));
            }
            return rows;
        }

        private FakeTable findTable(String catalog, String schema, String tableName) {
            for (FakeTable table : tables) {
                if (matches(catalog, table.catalogName) && matches(schema, table.schemaName) && table.tableName.equals(tableName)) {
                    return table;
                }
            }
            return null;
        }

        private boolean matches(String expected, String actual) {
            return expected == null || expected.equals(actual);
        }

        private boolean matchesPattern(String pattern, String value) {
            if (pattern == null || "%".equals(pattern)) {
                return true;
            }
            return value.equals(pattern);
        }

        private static FakeDatabase forUrl(String url) {
            if (url.startsWith("jdbc:postgresql:")) {
                return new FakeDatabase(
                    url,
                    "PostgreSQL",
                    "ai_test",
                    "public",
                    Arrays.asList(
                        new FakeTable(
                            "ai_test",
                            "public",
                            "sys_dept",
                            Arrays.asList(
                                new FakeColumn("id", Types.BIGINT, "BIGINT", false, true),
                                new FakeColumn("name", Types.VARCHAR, "VARCHAR", false, false)
                            ),
                            Arrays.asList("id"),
                            Collections.<FakeImportedKey>emptyList()
                        ),
                        new FakeTable(
                            "ai_test",
                            "public",
                            "sys_user",
                            Arrays.asList(
                                new FakeColumn("id", Types.BIGINT, "BIGINT", false, true),
                                new FakeColumn("dept_id", Types.BIGINT, "BIGINT", false, false),
                                new FakeColumn("name", Types.VARCHAR, "VARCHAR", false, false)
                            ),
                            Arrays.asList("id"),
                            Arrays.asList(new FakeImportedKey("dept_id", "sys_dept", "id"))
                        )
                    )
                );
            }
            return new FakeDatabase(
                url,
                "MySQL",
                "ai_test",
                null,
                Arrays.asList(
                    new FakeTable(
                        "ai_test",
                        null,
                        "sys_dept",
                        Arrays.asList(
                            new FakeColumn("id", Types.BIGINT, "BIGINT", false, true),
                            new FakeColumn("name", Types.VARCHAR, "VARCHAR", false, false)
                        ),
                        Arrays.asList("id"),
                        Collections.<FakeImportedKey>emptyList()
                    ),
                    new FakeTable(
                        "ai_test",
                        null,
                        "sys_user",
                        Arrays.asList(
                            new FakeColumn("id", Types.BIGINT, "BIGINT", false, true),
                            new FakeColumn("dept_id", Types.BIGINT, "BIGINT", false, false),
                            new FakeColumn("name", Types.VARCHAR, "VARCHAR", false, false)
                        ),
                        Arrays.asList("id"),
                        Arrays.asList(new FakeImportedKey("dept_id", "sys_dept", "id"))
                    )
                )
            );
        }

        private static Map<String, Object> row(Object... keyValues) {
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            for (int i = 0; i < keyValues.length; i += 2) {
                row.put(String.valueOf(keyValues[i]), keyValues[i + 1]);
            }
            return row;
        }
    }

    private static final class FakeTable {
        private final String catalogName;
        private final String schemaName;
        private final String tableName;
        private final List<FakeColumn> columns;
        private final List<String> primaryKeys;
        private final List<FakeImportedKey> importedKeys;

        private FakeTable(String catalogName,
                          String schemaName,
                          String tableName,
                          List<FakeColumn> columns,
                          List<String> primaryKeys,
                          List<FakeImportedKey> importedKeys) {
            this.catalogName = catalogName;
            this.schemaName = schemaName;
            this.tableName = tableName;
            this.columns = columns;
            this.primaryKeys = primaryKeys;
            this.importedKeys = importedKeys;
        }
    }

    private static final class FakeColumn {
        private final String columnName;
        private final int jdbcType;
        private final String typeName;
        private final boolean nullable;
        private final boolean autoIncrement;

        private FakeColumn(String columnName, int jdbcType, String typeName, boolean nullable, boolean autoIncrement) {
            this.columnName = columnName;
            this.jdbcType = jdbcType;
            this.typeName = typeName;
            this.nullable = nullable;
            this.autoIncrement = autoIncrement;
        }
    }

    private static final class FakeImportedKey {
        private final String fkColumnName;
        private final String pkTableName;
        private final String pkColumnName;

        private FakeImportedKey(String fkColumnName, String pkTableName, String pkColumnName) {
            this.fkColumnName = fkColumnName;
            this.pkTableName = pkTableName;
            this.pkColumnName = pkColumnName;
        }
    }
}
