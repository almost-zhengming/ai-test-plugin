package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class EndpointTestConfig {

    private final String baseUrl;
    private final Map<String, String> globalHeaders;
    private final String requestDraft;
    private final String contextSummary;

    public EndpointTestConfig(String baseUrl, Map<String, String> globalHeaders) {
        this(baseUrl, globalHeaders, "", "");
    }

    public EndpointTestConfig(String baseUrl, Map<String, String> globalHeaders, String requestDraft) {
        this(baseUrl, globalHeaders, requestDraft, "");
    }

    public EndpointTestConfig(String baseUrl,
                              Map<String, String> globalHeaders,
                              String requestDraft,
                              String contextSummary) {
        this.baseUrl = baseUrl == null ? "" : baseUrl.trim();
        this.globalHeaders = globalHeaders == null
            ? Collections.<String, String>emptyMap()
            : Collections.unmodifiableMap(new LinkedHashMap<String, String>(globalHeaders));
        this.requestDraft = requestDraft == null ? "" : requestDraft.trim();
        this.contextSummary = contextSummary == null ? "" : contextSummary.trim();
    }

    public String getBaseUrl() {
        return baseUrl;
    }

    public Map<String, String> getGlobalHeaders() {
        return globalHeaders;
    }

    public String getRequestDraft() {
        return requestDraft;
    }

    public String getContextSummary() {
        return contextSummary;
    }
}
