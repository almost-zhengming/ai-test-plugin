package com.aitest.plugin.idea;

final class IdeaJdbcConfig {
    private final String jdbcUrl;
    private final String username;
    private final String password;
    private final String driverClassName;

    IdeaJdbcConfig(String jdbcUrl, String username, String password, String driverClassName) {
        this.jdbcUrl = jdbcUrl;
        this.username = username;
        this.password = password;
        this.driverClassName = driverClassName;
    }

    String getJdbcUrl() {
        return jdbcUrl;
    }

    String getUsername() {
        return username;
    }

    String getPassword() {
        return password;
    }

    String getDriverClassName() {
        return driverClassName;
    }
}
