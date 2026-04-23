package com.aitest.plugin.core.model;

public final class AiAgentConfig {

    private final String baseUrl;
    private final String apiKey;
    private final String model;
    private final int connectTimeoutMillis;
    private final int readTimeoutMillis;
    private final int maxSteps;
    private final int maxSqlQueries;
    private final int maxHttpRequests;
    private final int maxSourceReads;
    private final int maxSourceResponseBytes;
    private final int aiRequestsPerMinute;
    private final int aiMaxRetries;
    private final int aiRetryBackoffMillis;

    public AiAgentConfig(String baseUrl,
                         String apiKey,
                         String model,
                         int connectTimeoutMillis,
                         int readTimeoutMillis,
                         int maxSteps,
                         int maxSqlQueries,
                         int maxHttpRequests,
                         int maxSourceReads,
                         int maxSourceResponseBytes,
                         int aiRequestsPerMinute,
                         int aiMaxRetries,
                         int aiRetryBackoffMillis) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.apiKey = apiKey == null ? "" : apiKey.trim();
        this.model = model == null ? "" : model.trim();
        this.connectTimeoutMillis = connectTimeoutMillis;
        this.readTimeoutMillis = readTimeoutMillis;
        this.maxSteps = maxSteps;
        this.maxSqlQueries = maxSqlQueries;
        this.maxHttpRequests = maxHttpRequests;
        this.maxSourceReads = maxSourceReads;
        this.maxSourceResponseBytes = maxSourceResponseBytes;
        this.aiRequestsPerMinute = aiRequestsPerMinute;
        this.aiMaxRetries = aiMaxRetries;
        this.aiRetryBackoffMillis = aiRetryBackoffMillis;
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public String getApiKey() {
        return apiKey;
    }

    public String getModel() {
        return model;
    }

    public int getConnectTimeoutMillis() {
        return connectTimeoutMillis;
    }

    public int getReadTimeoutMillis() {
        return readTimeoutMillis;
    }

    public int getMaxSteps() {
        return maxSteps;
    }

    public int getMaxSqlQueries() {
        return maxSqlQueries;
    }

    public int getMaxHttpRequests() {
        return maxHttpRequests;
    }

    public int getMaxSourceReads() {
        return maxSourceReads;
    }

    public int getMaxSourceResponseBytes() {
        return maxSourceResponseBytes;
    }

    public int getAiRequestsPerMinute() {
        return aiRequestsPerMinute;
    }

    public int getAiMaxRetries() {
        return aiMaxRetries;
    }

    public int getAiRetryBackoffMillis() {
        return aiRetryBackoffMillis;
    }
}
