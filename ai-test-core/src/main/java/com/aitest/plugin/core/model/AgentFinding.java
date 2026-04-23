package com.aitest.plugin.core.model;

public final class AgentFinding {

    private final String severity;
    private final String title;
    private final String evidence;

    public AgentFinding(String severity, String title, String evidence) {
        this.severity = severity == null ? "" : severity.trim();
        this.title = title == null ? "" : title.trim();
        this.evidence = evidence == null ? "" : evidence.trim();
    }

    public String getSeverity() {
        return severity;
    }

    public String getTitle() {
        return title;
    }

    public String getEvidence() {
        return evidence;
    }
}
