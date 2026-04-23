package com.aitest.plugin.core.model;

public final class AgentLogEntry {

    private final String category;
    private final String message;

    public AgentLogEntry(String category, String message) {
        this.category = category == null ? "" : category.trim();
        this.message = message == null ? "" : message.trim();
    }

    public String getCategory() {
        return category;
    }

    public String getMessage() {
        return message;
    }
}
