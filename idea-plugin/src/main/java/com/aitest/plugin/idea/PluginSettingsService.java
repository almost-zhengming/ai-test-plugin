package com.aitest.plugin.idea;

import com.intellij.openapi.components.PersistentStateComponent;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.components.State;
import com.intellij.openapi.components.Storage;
import com.intellij.openapi.components.StoragePathMacros;
import com.intellij.openapi.project.Project;

@Service(Service.Level.PROJECT)
@State(name = "AiTestPluginSettings", storages = @Storage(StoragePathMacros.WORKSPACE_FILE))
public final class PluginSettingsService implements PersistentStateComponent<PluginSettingsService.State> {

    private State state = new State();

    public static PluginSettingsService getInstance(Project project) {
        return project.getService(PluginSettingsService.class);
    }

    @Override
    public State getState() {
        return state;
    }

    @Override
    public void loadState(State state) {
        this.state = state == null ? new State() : state;
    }

    public void update(PluginSettingsSnapshot snapshot) {
        if (snapshot == null) {
            return;
        }
        state.analysisMode = snapshot.analysisMode;
        state.jdbcUrl = snapshot.jdbcUrl;
        state.jdbcUsername = snapshot.jdbcUsername;
        state.jdbcPassword = snapshot.jdbcPassword;
        state.jdbcDriver = snapshot.jdbcDriver;
        state.baseUrl = snapshot.baseUrl;
        state.globalHeaders = snapshot.globalHeaders;
        state.aiBaseUrl = snapshot.aiBaseUrl;
        state.aiApiKey = snapshot.aiApiKey;
        state.aiModel = snapshot.aiModel;
        state.aiConnectTimeoutMillis = snapshot.aiConnectTimeoutMillis;
        state.aiReadTimeoutMillis = snapshot.aiReadTimeoutMillis;
        state.aiMaxSteps = snapshot.aiMaxSteps;
        state.aiMaxSqlQueries = snapshot.aiMaxSqlQueries;
        state.aiMaxHttpRequests = snapshot.aiMaxHttpRequests;
        state.aiMaxSourceReads = snapshot.aiMaxSourceReads;
        state.aiMaxSourceResponseBytes = snapshot.aiMaxSourceResponseBytes;
        state.aiRequestsPerMinute = snapshot.aiRequestsPerMinute;
        state.aiMaxRetries = snapshot.aiMaxRetries;
        state.aiRetryBackoffMillis = snapshot.aiRetryBackoffMillis;
        state.manualHttpConnectTimeoutMillis = snapshot.manualHttpConnectTimeoutMillis;
        state.manualHttpReadTimeoutMillis = snapshot.manualHttpReadTimeoutMillis;
        state.precheckTcpTimeoutMillis = snapshot.precheckTcpTimeoutMillis;
        state.precheckHttpTimeoutMillis = snapshot.precheckHttpTimeoutMillis;
        state.schemaCacheTtlDays = snapshot.schemaCacheTtlDays;
        state.schemaMarkdownExportEnabled = snapshot.schemaMarkdownExportEnabled;
    }

    PluginSettingsSnapshot snapshot() {
        return new PluginSettingsSnapshot(
            defaultString(state.analysisMode),
            defaultString(state.jdbcUrl),
            defaultString(state.jdbcUsername),
            defaultString(state.jdbcPassword),
            defaultString(state.jdbcDriver),
            defaultString(state.baseUrl),
            defaultString(state.globalHeaders),
            defaultString(state.aiBaseUrl),
            defaultString(state.aiApiKey),
            defaultString(state.aiModel),
            defaultInt(state.aiConnectTimeoutMillis, 10_000),
            defaultInt(state.aiReadTimeoutMillis, 60_000),
            defaultInt(state.aiMaxSteps, 12),
            defaultInt(state.aiMaxSqlQueries, 3),
            defaultInt(state.aiMaxHttpRequests, 3),
            defaultInt(state.aiMaxSourceReads, 8),
            defaultInt(state.aiMaxSourceResponseBytes, 8 * 1024),
            defaultInt(state.aiRequestsPerMinute, 30),
            defaultInt(state.aiMaxRetries, 2),
            defaultInt(state.aiRetryBackoffMillis, 1500),
            defaultInt(state.manualHttpConnectTimeoutMillis, 10_000),
            defaultInt(state.manualHttpReadTimeoutMillis, 60_000),
            defaultInt(state.precheckTcpTimeoutMillis, 3_000),
            defaultInt(state.precheckHttpTimeoutMillis, 3_000),
            defaultInt(state.schemaCacheTtlDays, 7),
            state.schemaMarkdownExportEnabled == null ? true : state.schemaMarkdownExportEnabled.booleanValue()
        );
    }

    private String defaultString(String value) {
        return value == null ? "" : value;
    }

    private int defaultInt(Integer value, int fallback) {
        return value == null || value.intValue() <= 0 ? fallback : value.intValue();
    }

    public static final class State {
        public String analysisMode = "";
        public String jdbcUrl = "";
        public String jdbcUsername = "";
        public String jdbcPassword = "";
        public String jdbcDriver = "";
        public String baseUrl = "";
        public String globalHeaders = "";
        public String aiBaseUrl = "";
        public String aiApiKey = "";
        public String aiModel = "";
        public Integer aiConnectTimeoutMillis = 10_000;
        public Integer aiReadTimeoutMillis = 60_000;
        public Integer aiMaxSteps = 12;
        public Integer aiMaxSqlQueries = 3;
        public Integer aiMaxHttpRequests = 3;
        public Integer aiMaxSourceReads = 8;
        public Integer aiMaxSourceResponseBytes = 8 * 1024;
        public Integer aiRequestsPerMinute = 30;
        public Integer aiMaxRetries = 2;
        public Integer aiRetryBackoffMillis = 1500;
        public Integer manualHttpConnectTimeoutMillis = 10_000;
        public Integer manualHttpReadTimeoutMillis = 60_000;
        public Integer precheckTcpTimeoutMillis = 3_000;
        public Integer precheckHttpTimeoutMillis = 3_000;
        public Integer schemaCacheTtlDays = 7;
        public Boolean schemaMarkdownExportEnabled = Boolean.TRUE;
    }

    static final class PluginSettingsSnapshot {
        private final String analysisMode;
        private final String jdbcUrl;
        private final String jdbcUsername;
        private final String jdbcPassword;
        private final String jdbcDriver;
        private final String baseUrl;
        private final String globalHeaders;
        private final String aiBaseUrl;
        private final String aiApiKey;
        private final String aiModel;
        private final int aiConnectTimeoutMillis;
        private final int aiReadTimeoutMillis;
        private final int aiMaxSteps;
        private final int aiMaxSqlQueries;
        private final int aiMaxHttpRequests;
        private final int aiMaxSourceReads;
        private final int aiMaxSourceResponseBytes;
        private final int aiRequestsPerMinute;
        private final int aiMaxRetries;
        private final int aiRetryBackoffMillis;
        private final int manualHttpConnectTimeoutMillis;
        private final int manualHttpReadTimeoutMillis;
        private final int precheckTcpTimeoutMillis;
        private final int precheckHttpTimeoutMillis;
        private final int schemaCacheTtlDays;
        private final boolean schemaMarkdownExportEnabled;

        PluginSettingsSnapshot(String analysisMode,
                               String jdbcUrl,
                               String jdbcUsername,
                               String jdbcPassword,
                               String jdbcDriver,
                               String baseUrl,
                               String globalHeaders,
                               String aiBaseUrl,
                               String aiApiKey,
                               String aiModel,
                               int aiConnectTimeoutMillis,
                               int aiReadTimeoutMillis,
                               int aiMaxSteps,
                               int aiMaxSqlQueries,
                               int aiMaxHttpRequests,
                               int aiMaxSourceReads,
                               int aiMaxSourceResponseBytes,
                               int aiRequestsPerMinute,
                               int aiMaxRetries,
                               int aiRetryBackoffMillis,
                               int manualHttpConnectTimeoutMillis,
                               int manualHttpReadTimeoutMillis,
                               int precheckTcpTimeoutMillis,
                               int precheckHttpTimeoutMillis,
                               int schemaCacheTtlDays,
                               boolean schemaMarkdownExportEnabled) {
            this.analysisMode = analysisMode;
            this.jdbcUrl = jdbcUrl;
            this.jdbcUsername = jdbcUsername;
            this.jdbcPassword = jdbcPassword;
            this.jdbcDriver = jdbcDriver;
            this.baseUrl = baseUrl;
            this.globalHeaders = globalHeaders;
            this.aiBaseUrl = aiBaseUrl;
            this.aiApiKey = aiApiKey;
            this.aiModel = aiModel;
            this.aiConnectTimeoutMillis = aiConnectTimeoutMillis;
            this.aiReadTimeoutMillis = aiReadTimeoutMillis;
            this.aiMaxSteps = aiMaxSteps;
            this.aiMaxSqlQueries = aiMaxSqlQueries;
            this.aiMaxHttpRequests = aiMaxHttpRequests;
            this.aiMaxSourceReads = aiMaxSourceReads;
            this.aiMaxSourceResponseBytes = aiMaxSourceResponseBytes;
            this.aiRequestsPerMinute = aiRequestsPerMinute;
            this.aiMaxRetries = aiMaxRetries;
            this.aiRetryBackoffMillis = aiRetryBackoffMillis;
            this.manualHttpConnectTimeoutMillis = manualHttpConnectTimeoutMillis;
            this.manualHttpReadTimeoutMillis = manualHttpReadTimeoutMillis;
            this.precheckTcpTimeoutMillis = precheckTcpTimeoutMillis;
            this.precheckHttpTimeoutMillis = precheckHttpTimeoutMillis;
            this.schemaCacheTtlDays = schemaCacheTtlDays;
            this.schemaMarkdownExportEnabled = schemaMarkdownExportEnabled;
        }

        String getAnalysisMode() {
            return analysisMode;
        }

        String getJdbcUrl() {
            return jdbcUrl;
        }

        String getJdbcUsername() {
            return jdbcUsername;
        }

        String getJdbcPassword() {
            return jdbcPassword;
        }

        String getJdbcDriver() {
            return jdbcDriver;
        }

        String getBaseUrl() {
            return baseUrl;
        }

        String getGlobalHeaders() {
            return globalHeaders;
        }

        String getAiBaseUrl() {
            return aiBaseUrl;
        }

        String getAiApiKey() {
            return aiApiKey;
        }

        String getAiModel() {
            return aiModel;
        }

        int getAiConnectTimeoutMillis() {
            return aiConnectTimeoutMillis;
        }

        int getAiReadTimeoutMillis() {
            return aiReadTimeoutMillis;
        }

        int getAiMaxSteps() {
            return aiMaxSteps;
        }

        int getAiMaxSqlQueries() {
            return aiMaxSqlQueries;
        }

        int getAiMaxHttpRequests() {
            return aiMaxHttpRequests;
        }

        int getAiMaxSourceReads() {
            return aiMaxSourceReads;
        }

        int getAiMaxSourceResponseBytes() {
            return aiMaxSourceResponseBytes;
        }

        int getAiRequestsPerMinute() {
            return aiRequestsPerMinute;
        }

        int getAiMaxRetries() {
            return aiMaxRetries;
        }

        int getAiRetryBackoffMillis() {
            return aiRetryBackoffMillis;
        }

        int getManualHttpConnectTimeoutMillis() {
            return manualHttpConnectTimeoutMillis;
        }

        int getManualHttpReadTimeoutMillis() {
            return manualHttpReadTimeoutMillis;
        }

        int getPrecheckTcpTimeoutMillis() {
            return precheckTcpTimeoutMillis;
        }

        int getPrecheckHttpTimeoutMillis() {
            return precheckHttpTimeoutMillis;
        }

        int getSchemaCacheTtlDays() {
            return schemaCacheTtlDays;
        }

        boolean isSchemaMarkdownExportEnabled() {
            return schemaMarkdownExportEnabled;
        }
    }
}
