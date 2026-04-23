package com.aitest.plugin.core.model;

public final class DatasourceConfig {

    private final String profile;
    private final String sourceFile;
    private final String url;
    private final String username;
    private final String password;
    private final String driverClassName;
    private final boolean complete;
    private final boolean usesPlaceholders;

    public DatasourceConfig(String profile,
                            String sourceFile,
                            String url,
                            String username,
                            String password,
                            String driverClassName,
                            boolean complete,
                            boolean usesPlaceholders) {
        this.profile = profile;
        this.sourceFile = sourceFile;
        this.url = url;
        this.username = username;
        this.password = password;
        this.driverClassName = driverClassName;
        this.complete = complete;
        this.usesPlaceholders = usesPlaceholders;
    }

    public String getProfile() {
        return profile;
    }

    public String getSourceFile() {
        return sourceFile;
    }

    public String getUrl() {
        return url;
    }

    public String getUsername() {
        return username;
    }

    public String getPassword() {
        return password;
    }

    public String getDriverClassName() {
        return driverClassName;
    }

    public boolean isComplete() {
        return complete;
    }

    public boolean isUsesPlaceholders() {
        return usesPlaceholders;
    }
}
