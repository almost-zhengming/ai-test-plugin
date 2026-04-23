package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.List;

public final class EndpointTestReport {

    private final String summary;
    private final List<AgentLogEntry> logs;
    private final List<AgentFinding> findings;
    private final List<ReadonlySqlResult> sqlResults;
    private final List<HttpTestResponse> httpResponses;

    public EndpointTestReport(String summary,
                              List<AgentLogEntry> logs,
                              List<AgentFinding> findings,
                              List<ReadonlySqlResult> sqlResults,
                              List<HttpTestResponse> httpResponses) {
        this.summary = summary == null ? "" : summary.trim();
        this.logs = logs == null ? Collections.<AgentLogEntry>emptyList() : Collections.unmodifiableList(logs);
        this.findings = findings == null ? Collections.<AgentFinding>emptyList() : Collections.unmodifiableList(findings);
        this.sqlResults = sqlResults == null ? Collections.<ReadonlySqlResult>emptyList() : Collections.unmodifiableList(sqlResults);
        this.httpResponses = httpResponses == null ? Collections.<HttpTestResponse>emptyList() : Collections.unmodifiableList(httpResponses);
    }

    public String getSummary() {
        return summary;
    }

    public List<AgentLogEntry> getLogs() {
        return logs;
    }

    public List<AgentFinding> getFindings() {
        return findings;
    }

    public List<ReadonlySqlResult> getSqlResults() {
        return sqlResults;
    }

    public List<HttpTestResponse> getHttpResponses() {
        return httpResponses;
    }
}
