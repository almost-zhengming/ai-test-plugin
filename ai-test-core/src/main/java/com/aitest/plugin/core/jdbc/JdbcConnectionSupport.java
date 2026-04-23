package com.aitest.plugin.core.jdbc;

import com.aitest.plugin.core.model.DatabaseType;
import com.aitest.plugin.core.model.DatasourceConfig;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Properties;
import java.util.Set;

public final class JdbcConnectionSupport {

    private JdbcConnectionSupport() {
    }

    public static Connection openConnection(DatasourceConfig datasourceConfig) throws SQLException {
        if (datasourceConfig == null || !datasourceConfig.isComplete()) {
            throw new IllegalArgumentException("A complete datasource config is required");
        }

        DatasourceConfig effectiveConfig = normalizeDatasourceConfig(datasourceConfig);
        Properties properties = buildProperties(effectiveConfig);
        List<String> candidateUrls = buildCandidateUrls(effectiveConfig.getUrl());
        List<SQLException> failures = new ArrayList<SQLException>();
        for (String candidateUrl : candidateUrls) {
            try {
                return DriverManager.getConnection(candidateUrl, properties);
            } catch (SQLException exception) {
                failures.add(exception);
            }
        }

        SQLException lastFailure = failures.isEmpty() ? new SQLException("No JDBC connection attempt was made") : failures.get(failures.size() - 1);
        SQLException wrapped = new SQLException(
            "Failed to connect using URLs: " + joinUrls(candidateUrls) + ". Last error: " + safeMessage(lastFailure),
            lastFailure
        );
        for (int i = 0; i < failures.size() - 1; i++) {
            wrapped.addSuppressed(failures.get(i));
        }
        throw wrapped;
    }

    public static DatasourceConfig normalizeDatasourceConfig(DatasourceConfig datasourceConfig) {
        if (datasourceConfig == null) {
            return null;
        }
        String normalizedUrl = datasourceConfig.getUrl();
        if (DatabaseType.fromUrl(normalizedUrl) == DatabaseType.POSTGRESQL) {
            normalizedUrl = preparePostgresCompatibilityUrl(normalizedUrl);
        }
        if (equalsValue(normalizedUrl, datasourceConfig.getUrl())) {
            return datasourceConfig;
        }
        return new DatasourceConfig(
            datasourceConfig.getProfile(),
            datasourceConfig.getSourceFile(),
            normalizedUrl,
            datasourceConfig.getUsername(),
            datasourceConfig.getPassword(),
            datasourceConfig.getDriverClassName(),
            datasourceConfig.isComplete(),
            datasourceConfig.isUsesPlaceholders()
        );
    }

    public static String preparePrimaryUrl(String jdbcUrl) {
        if (jdbcUrl == null) {
            return null;
        }
        String prepared = jdbcUrl;
        if (DatabaseType.fromUrl(prepared) == DatabaseType.POSTGRESQL) {
            prepared = appendQueryParameterIfMissing(prepared, "connectTimeout", "5");
            prepared = appendQueryParameterIfMissing(prepared, "socketTimeout", "10");
        }
        return prepared;
    }

    public static String prepareFallbackUrl(String preparedJdbcUrl) {
        if (preparedJdbcUrl == null) {
            return null;
        }
        if (DatabaseType.fromUrl(preparedJdbcUrl) != DatabaseType.POSTGRESQL) {
            return null;
        }
        if (hasQueryParameter(preparedJdbcUrl, "sslmode")) {
            return null;
        }
        return appendQueryParameterIfMissing(preparedJdbcUrl, "sslmode", "disable");
    }

    public static List<String> buildCandidateUrls(String jdbcUrl) {
        Set<String> candidates = new LinkedHashSet<String>();
        String primaryUrl = preparePrimaryUrl(jdbcUrl);
        if (DatabaseType.fromUrl(primaryUrl) == DatabaseType.POSTGRESQL) {
            addIfPresent(candidates, preparePostgresCompatibilityUrl(jdbcUrl));
        }

        addIfPresent(candidates, primaryUrl);
        addIfPresent(candidates, prepareFallbackUrl(primaryUrl));

        if (DatabaseType.fromUrl(primaryUrl) == DatabaseType.POSTGRESQL) {
            String primaryWithSchema = appendQueryParameterIfMissing(primaryUrl, "currentSchema", "public");
            addIfPresent(candidates, primaryWithSchema);
            addIfPresent(candidates, prepareFallbackUrl(primaryWithSchema));
        }
        return new ArrayList<String>(candidates);
    }

    public static String preparePostgresCompatibilityUrl(String jdbcUrl) {
        if (jdbcUrl == null) {
            return null;
        }
        if (DatabaseType.fromUrl(jdbcUrl) != DatabaseType.POSTGRESQL) {
            return preparePrimaryUrl(jdbcUrl);
        }
        String prepared = jdbcUrl;
        prepared = appendQueryParameterIfMissing(prepared, "currentSchema", "public");
        prepared = appendQueryParameterIfMissing(prepared, "sslmode", "disable");
        prepared = appendQueryParameterIfMissing(prepared, "connectTimeout", "5");
        prepared = appendQueryParameterIfMissing(prepared, "socketTimeout", "10");
        return prepared;
    }

    private static Properties buildProperties(DatasourceConfig datasourceConfig) {
        Properties properties = new Properties();
        properties.setProperty("user", safeValue(datasourceConfig.getUsername()));
        if (datasourceConfig.getPassword() != null) {
            properties.setProperty("password", datasourceConfig.getPassword());
        }
        return properties;
    }

    private static boolean hasQueryParameter(String jdbcUrl, String key) {
        String lowerUrl = jdbcUrl.toLowerCase();
        String lowerKey = key.toLowerCase();
        return lowerUrl.contains("?" + lowerKey + "=") || lowerUrl.contains("&" + lowerKey + "=");
    }

    private static String appendQueryParameterIfMissing(String jdbcUrl, String key, String value) {
        if (jdbcUrl == null || hasQueryParameter(jdbcUrl, key)) {
            return jdbcUrl;
        }
        return jdbcUrl + (jdbcUrl.contains("?") ? "&" : "?") + key + "=" + value;
    }

    private static void addIfPresent(Set<String> candidates, String jdbcUrl) {
        if (jdbcUrl != null && !jdbcUrl.trim().isEmpty()) {
            candidates.add(jdbcUrl);
        }
    }

    private static String joinUrls(List<String> urls) {
        StringBuilder builder = new StringBuilder();
        for (int i = 0; i < urls.size(); i++) {
            if (i > 0) {
                builder.append(" | ");
            }
            builder.append(urls.get(i));
        }
        return builder.toString();
    }

    private static String safeMessage(SQLException exception) {
        return exception.getMessage() == null ? "<no detail>" : exception.getMessage();
    }

    private static boolean equalsValue(String left, String right) {
        if (left == null) {
            return right == null;
        }
        return left.equals(right);
    }

    private static String safeValue(String value) {
        return value == null ? "" : value;
    }
}
