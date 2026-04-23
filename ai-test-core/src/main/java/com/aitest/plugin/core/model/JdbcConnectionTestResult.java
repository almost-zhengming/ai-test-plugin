package com.aitest.plugin.core.model;

public final class JdbcConnectionTestResult {

    private final boolean success;
    private final String message;

    public JdbcConnectionTestResult(boolean success, String message) {
        this.success = success;
        this.message = message == null ? "" : message.trim();
    }

    public boolean isSuccess() {
        return success;
    }

    public String getMessage() {
        return message;
    }
}
