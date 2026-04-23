package com.aitest.plugin.core.agent;

public interface AgentLogger {

    void log(String category, String message);

    default void logAiRequest(int round, String requestJson) {
    }

    default void logAiResponse(int round, String responseJson) {
    }

    default void logToolCall(String toolName, String argumentsJson, String resultJson) {
    }

    default void logToolError(String toolName, String argumentsJson, String errorMessage) {
    }
}
