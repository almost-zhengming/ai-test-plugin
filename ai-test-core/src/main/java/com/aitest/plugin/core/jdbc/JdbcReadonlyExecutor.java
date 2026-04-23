package com.aitest.plugin.core.jdbc;

import com.aitest.plugin.core.model.DatasourceConfig;
import com.aitest.plugin.core.model.JdbcConnectionTestResult;
import com.aitest.plugin.core.model.ReadonlySqlRequest;
import com.aitest.plugin.core.model.ReadonlySqlResult;

import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.ResultSetMetaData;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class JdbcReadonlyExecutor {

    private final ReadonlySqlGuard sqlGuard;

    public JdbcReadonlyExecutor() {
        this(new ReadonlySqlGuard());
    }

    public JdbcReadonlyExecutor(ReadonlySqlGuard sqlGuard) {
        this.sqlGuard = sqlGuard;
    }

    public ReadonlySqlResult execute(DatasourceConfig datasourceConfig, ReadonlySqlRequest request) throws Exception {
        if (datasourceConfig == null || !datasourceConfig.isComplete()) {
            throw new IllegalArgumentException("A complete datasource config is required");
        }
        if (request == null) {
            throw new IllegalArgumentException("ReadonlySqlRequest is required");
        }
        DatasourceConfig effectiveConfig = JdbcConnectionSupport.normalizeDatasourceConfig(datasourceConfig);

        String sanitizedSql = sqlGuard.sanitize(request.getSql());
        if (effectiveConfig.getDriverClassName() != null && !effectiveConfig.getDriverClassName().trim().isEmpty()) {
            Class.forName(effectiveConfig.getDriverClassName());
        }

        Connection connection = JdbcConnectionSupport.openConnection(effectiveConfig);
        try {
            connection.setReadOnly(true);
            Statement statement = connection.createStatement();
            try {
                statement.setQueryTimeout(10);
                ResultSet resultSet = statement.executeQuery(sanitizedSql);
                try {
                    return toResult(sanitizedSql, resultSet, request.getMaxRows());
                } finally {
                    resultSet.close();
                }
            } finally {
                statement.close();
            }
        } finally {
            connection.close();
        }
    }

    public JdbcConnectionTestResult testConnection(DatasourceConfig datasourceConfig) {
        if (datasourceConfig == null || !datasourceConfig.isComplete()) {
            return new JdbcConnectionTestResult(false, "缺少完整的数据源配置");
        }
        try {
            DatasourceConfig effectiveConfig = JdbcConnectionSupport.normalizeDatasourceConfig(datasourceConfig);
            if (effectiveConfig.getDriverClassName() != null && !effectiveConfig.getDriverClassName().trim().isEmpty()) {
                Class.forName(effectiveConfig.getDriverClassName());
            }
            Connection connection = JdbcConnectionSupport.openConnection(effectiveConfig);
            try {
                connection.setReadOnly(true);
                String productName = connection.getMetaData().getDatabaseProductName();
                String catalog = safeValue(connection.getCatalog());
                String schema = safeSchema(connection);
                return new JdbcConnectionTestResult(true,
                    "连接成功: " + productName + " catalog=" + catalog + " schema=" + schema);
            } finally {
                connection.close();
            }
        } catch (Exception exception) {
            return new JdbcConnectionTestResult(false, exception.getClass().getSimpleName() + ": " + safeValue(exception.getMessage()));
        }
    }

    private ReadonlySqlResult toResult(String sql, ResultSet resultSet, int maxRows) throws Exception {
        ResultSetMetaData metadata = resultSet.getMetaData();
        int columnCount = metadata.getColumnCount();
        List<String> columns = new ArrayList<String>();
        for (int i = 1; i <= columnCount; i++) {
            columns.add(metadata.getColumnLabel(i));
        }

        List<Map<String, Object>> rows = new ArrayList<Map<String, Object>>();
        boolean truncated = false;
        while (resultSet.next()) {
            if (rows.size() >= maxRows) {
                truncated = true;
                break;
            }
            Map<String, Object> row = new LinkedHashMap<String, Object>();
            for (int i = 1; i <= columnCount; i++) {
                row.put(columns.get(i - 1), resultSet.getObject(i));
            }
            rows.add(row);
        }
        return new ReadonlySqlResult(sql, columns, rows, truncated);
    }

    private String safeValue(String value) {
        return value == null || value.trim().isEmpty() ? "<unknown>" : value;
    }

    private String safeSchema(Connection connection) {
        try {
            return safeValue(connection.getSchema());
        } catch (Exception exception) {
            return "<unknown>";
        }
    }
}
