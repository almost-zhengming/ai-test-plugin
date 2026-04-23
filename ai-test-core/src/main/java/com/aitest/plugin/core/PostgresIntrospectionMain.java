package com.aitest.plugin.core;

import java.sql.Connection;
import java.sql.DatabaseMetaData;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.List;
import java.util.Properties;

public final class PostgresIntrospectionMain {

    private PostgresIntrospectionMain() {
    }

    public static void main(String[] args) throws Exception {
        if (args.length < 4) {
            System.err.println("Usage: PostgresIntrospectionMain <jdbcUrl> <username> <password> <driverClassName>");
            System.exit(1);
        }

        Class.forName(args[3]);
        Properties properties = new Properties();
        properties.setProperty("user", args[1]);
        properties.setProperty("password", args[2]);

        try (Connection connection = DriverManager.getConnection(args[0], properties)) {
            connection.setReadOnly(true);
            DatabaseMetaData metaData = connection.getMetaData();

            System.out.println("Connection");
            System.out.println("- product=" + metaData.getDatabaseProductName());
            System.out.println("- url=" + metaData.getURL());
            System.out.println("- catalog=" + connection.getCatalog());
            System.out.println("- schema=" + connection.getSchema());

            System.out.println();
            System.out.println("Current Session");
            printQuery(connection, "select current_database() as current_database, current_schema() as current_schema, current_user as current_user");

            System.out.println();
            System.out.println("Metadata Schemas");
            printSchemas(metaData);

            System.out.println();
            System.out.println("Metadata Tables");
            printTables(metaData, connection.getCatalog(), connection.getSchema(), "%");

            System.out.println();
            System.out.println("Metadata Tables Fallback");
            printTables(metaData, null, "public", "%");
            printTables(metaData, connection.getCatalog(), null, "%");
            printTables(metaData, null, null, "%");

            System.out.println();
            System.out.println("information_schema.tables");
            printQuery(connection,
                "select table_schema, table_name " +
                    "from information_schema.tables " +
                    "where table_type = 'BASE TABLE' " +
                    "and table_schema not in ('pg_catalog', 'information_schema') " +
                    "order by table_schema, table_name");

            System.out.println();
            System.out.println("pg_tables");
            printQuery(connection,
                "select schemaname, tablename " +
                    "from pg_tables " +
                    "where schemaname not in ('pg_catalog', 'information_schema') " +
                    "order by schemaname, tablename");
        }
    }

    private static void printSchemas(DatabaseMetaData metaData) throws SQLException {
        try (ResultSet resultSet = metaData.getSchemas()) {
            List<String> rows = new ArrayList<String>();
            while (resultSet.next()) {
                rows.add("- " + resultSet.getString("TABLE_SCHEM"));
            }
            if (rows.isEmpty()) {
                System.out.println("- <none>");
                return;
            }
            for (String row : rows) {
                System.out.println(row);
            }
        }
    }

    private static void printTables(DatabaseMetaData metaData, String catalog, String schema, String pattern) throws SQLException {
        System.out.println("catalog=" + catalog + " schema=" + schema + " pattern=" + pattern);
        try (ResultSet resultSet = metaData.getTables(catalog, schema, pattern, new String[] {"TABLE"})) {
            List<String> rows = new ArrayList<String>();
            while (resultSet.next()) {
                rows.add("- " + resultSet.getString("TABLE_SCHEM") + "." + resultSet.getString("TABLE_NAME"));
            }
            if (rows.isEmpty()) {
                System.out.println("- <none>");
                return;
            }
            for (String row : rows) {
                System.out.println(row);
            }
        }
    }

    private static void printQuery(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql);
             ResultSet resultSet = statement.executeQuery()) {
            int columnCount = resultSet.getMetaData().getColumnCount();
            boolean found = false;
            while (resultSet.next()) {
                found = true;
                StringBuilder builder = new StringBuilder("- ");
                for (int i = 1; i <= columnCount; i++) {
                    if (i > 1) {
                        builder.append(", ");
                    }
                    builder.append(resultSet.getMetaData().getColumnLabel(i))
                        .append("=")
                        .append(resultSet.getString(i));
                }
                System.out.println(builder.toString());
            }
            if (!found) {
                System.out.println("- <none>");
            }
        }
    }
}
