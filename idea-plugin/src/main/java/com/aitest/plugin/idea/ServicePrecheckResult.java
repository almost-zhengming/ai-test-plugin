package com.aitest.plugin.idea;

import java.util.Collections;
import java.util.List;

final class ServicePrecheckResult {

    enum Decision {
        CONTINUE,
        CONFIRM
    }

    private final boolean success;
    private final Decision decision;
    private final PluginStatus status;
    private final String summary;
    private final List<String> logs;

    ServicePrecheckResult(boolean success, Decision decision, PluginStatus status, String summary, List<String> logs) {
        this.success = success;
        this.decision = decision == null ? Decision.CONFIRM : decision;
        this.status = status == null ? PluginStatus.SERVICE_PRECHECK_NOT_PASSED : status;
        this.summary = summary == null ? "" : summary;
        this.logs = logs == null ? Collections.<String>emptyList() : Collections.unmodifiableList(logs);
    }

    boolean isSuccess() {
        return success;
    }

    Decision getDecision() {
        return decision;
    }

    PluginStatus getStatus() {
        return status;
    }

    String getSummary() {
        return summary;
    }

    List<String> getLogs() {
        return logs;
    }
}
