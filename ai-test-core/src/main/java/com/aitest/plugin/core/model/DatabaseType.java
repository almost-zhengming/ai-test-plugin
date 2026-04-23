package com.aitest.plugin.core.model;

public enum DatabaseType {
    MYSQL,
    POSTGRESQL,
    UNKNOWN;

    public static DatabaseType fromUrl(String url) {
        if (url == null) {
            return UNKNOWN;
        }
        String normalized = url.toLowerCase();
        if (normalized.startsWith("jdbc:mysql:")) {
            return MYSQL;
        }
        if (normalized.startsWith("jdbc:postgresql:")) {
            return POSTGRESQL;
        }
        return UNKNOWN;
    }

    public static DatabaseType fromProductName(String productName) {
        if (productName == null) {
            return UNKNOWN;
        }
        String normalized = productName.toLowerCase();
        if (normalized.contains("mysql")) {
            return MYSQL;
        }
        if (normalized.contains("postgres")) {
            return POSTGRESQL;
        }
        return UNKNOWN;
    }
}
