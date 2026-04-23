package com.aitest.plugin.idea;

import java.util.Collections;
import java.util.List;

final class IdeaServiceConfig {

    private final String inferredBaseUrl;
    private final String activeProfile;
    private final String sourceSummary;
    private final String runConfigurationName;
    private final String host;
    private final String port;
    private final String contextPath;
    private final String servletPath;
    private final boolean sslEnabled;
    private final String managementPort;
    private final List<String> warnings;

    IdeaServiceConfig(String inferredBaseUrl,
                      String activeProfile,
                      String sourceSummary,
                      String runConfigurationName,
                      String host,
                      String port,
                      String contextPath,
                      String servletPath,
                      boolean sslEnabled,
                      String managementPort,
                      List<String> warnings) {
        this.inferredBaseUrl = safe(inferredBaseUrl);
        this.activeProfile = safe(activeProfile);
        this.sourceSummary = safe(sourceSummary);
        this.runConfigurationName = safe(runConfigurationName);
        this.host = safe(host);
        this.port = safe(port);
        this.contextPath = safe(contextPath);
        this.servletPath = safe(servletPath);
        this.sslEnabled = sslEnabled;
        this.managementPort = safe(managementPort);
        this.warnings = warnings == null ? Collections.<String>emptyList() : Collections.unmodifiableList(warnings);
    }

    String getInferredBaseUrl() {
        return inferredBaseUrl;
    }

    String getActiveProfile() {
        return activeProfile;
    }

    String getSourceSummary() {
        return sourceSummary;
    }

    String getRunConfigurationName() {
        return runConfigurationName;
    }

    String getHost() {
        return host;
    }

    String getPort() {
        return port;
    }

    String getContextPath() {
        return contextPath;
    }

    String getServletPath() {
        return servletPath;
    }

    boolean isSslEnabled() {
        return sslEnabled;
    }

    String getManagementPort() {
        return managementPort;
    }

    List<String> getWarnings() {
        return warnings;
    }

    boolean hasInferredBaseUrl() {
        return !inferredBaseUrl.isEmpty();
    }

    private static String safe(String value) {
        return value == null ? "" : value.trim();
    }
}
