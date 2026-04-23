package com.aitest.plugin.core.agent;

import com.aitest.plugin.core.model.AiAgentConfig;
import com.aitest.plugin.core.model.AiConnectionTestResult;
import com.aitest.plugin.core.util.Jsons;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class OpenAiCompatibleClient {

    private final AiAgentConfig config;
    private final AiRateLimiter rateLimiter;

    public OpenAiCompatibleClient(AiAgentConfig config) {
        this(config, config == null ? NoopAiRateLimiter.INSTANCE : new MinIntervalAiRateLimiter(config.getAiRequestsPerMinute()));
    }

    public OpenAiCompatibleClient(AiAgentConfig config, AiRateLimiter rateLimiter) {
        this.config = config;
        this.rateLimiter = rateLimiter == null ? NoopAiRateLimiter.INSTANCE : rateLimiter;
    }

    public CompletionResponse complete(List<Map<String, Object>> messages, List<AgentTool> tools) throws Exception {
        return completeWithToolDefinitions(messages, buildToolDefinitions(tools));
    }

    public CompletionResponse completeWithToolDefinitions(List<Map<String, Object>> messages,
                                                          List<Map<String, Object>> toolDefinitions) throws Exception {
        Map<String, Object> body = new LinkedHashMap<String, Object>();
        body.put("model", config.getModel());
        body.put("messages", messages);
        body.put("tool_choice", "auto");
        body.put("temperature", 0.2d);
        body.put("tools", toolDefinitions == null ? new ArrayList<Map<String, Object>>() : toolDefinitions);
        String requestBodyJson = Jsons.stringify(body);
        int maxAttempts = Math.max(1, config.getAiMaxRetries() + 1);
        ApiResponse lastFailure = null;
        for (int attempt = 0; attempt < maxAttempts; attempt++) {
            waitForPermit();
            ApiResponse apiResponse = sendRequest(requestBodyJson);
            if (apiResponse.isSuccess()) {
                return parseCompletion(apiResponse.body, requestBodyJson);
            }
            lastFailure = apiResponse;
            if (!shouldRetry(apiResponse.statusCode, attempt, maxAttempts)) {
                break;
            }
            sleepWithBackoff(resolveRetryDelayMillis(apiResponse.retryAfterMillis, attempt));
        }
        int statusCode = lastFailure == null ? -1 : lastFailure.statusCode;
        String responseBody = lastFailure == null ? "" : lastFailure.body;
        throw new IllegalStateException("AI API request failed with status " + statusCode + ": " + responseBody);
    }

    public AiConnectionTestResult testConnection() {
        try {
            List<Map<String, Object>> messages = new ArrayList<Map<String, Object>>();
            Map<String, Object> message = new LinkedHashMap<String, Object>();
            message.put("role", "user");
            message.put("content", "Reply with OK");
            messages.add(message);
            CompletionResponse response = complete(messages, new ArrayList<AgentTool>());
            String content = response.getContent();
            return new AiConnectionTestResult(true, isEmpty(content) ? "AI 接口可用" : content);
        } catch (Exception exception) {
            return new AiConnectionTestResult(false, exception.getClass().getSimpleName() + ": " + safeMessage(exception));
        }
    }

    private URI buildUri(String baseUrl) {
        String normalized = baseUrl == null ? "" : baseUrl.trim();
        if (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        if (!normalized.endsWith("/chat/completions")) {
            normalized = normalized + "/chat/completions";
        }
        return URI.create(normalized);
    }

    private ApiResponse sendRequest(String requestBodyJson) throws Exception {
        HttpURLConnection connection = (HttpURLConnection) buildUri(config.getBaseUrl()).toURL().openConnection();
        connection.setRequestMethod("POST");
        connection.setConnectTimeout(config.getConnectTimeoutMillis());
        connection.setReadTimeout(config.getReadTimeoutMillis());
        connection.setDoOutput(true);
        connection.setRequestProperty("Content-Type", "application/json");
        connection.setRequestProperty("Authorization", "Bearer " + config.getApiKey());
        OutputStream outputStream = connection.getOutputStream();
        try {
            outputStream.write(requestBodyJson.getBytes(StandardCharsets.UTF_8));
        } finally {
            outputStream.close();
        }

        int statusCode = connection.getResponseCode();
        String responseBody = readBody(statusCode >= 200 && statusCode < 300 ? connection.getInputStream() : connection.getErrorStream());
        return new ApiResponse(statusCode, responseBody, parseRetryAfterMillis(connection.getHeaderField("Retry-After")));
    }

    private CompletionResponse parseCompletion(String responseBody, String requestBodyJson) {
        Map<String, Object> root = Jsons.asObject(Jsons.parse(responseBody));
        List<Object> choices = Jsons.asArray(root.get("choices"));
        if (choices.isEmpty()) {
            throw new IllegalStateException("AI API returned no choices");
        }
        Map<String, Object> firstChoice = Jsons.asObject(choices.get(0));
        Map<String, Object> message = Jsons.asObject(firstChoice.get("message"));
        String content = Jsons.asString(message.get("content"));

        List<ToolCall> toolCalls = new ArrayList<ToolCall>();
        for (Object toolCallObject : Jsons.asArray(message.get("tool_calls"))) {
            Map<String, Object> toolCallMap = Jsons.asObject(toolCallObject);
            Map<String, Object> functionMap = Jsons.asObject(toolCallMap.get("function"));
            toolCalls.add(new ToolCall(
                Jsons.asString(toolCallMap.get("id")),
                Jsons.asString(functionMap.get("name")),
                Jsons.asString(functionMap.get("arguments"))
            ));
        }
        return new CompletionResponse(content, toolCalls, requestBodyJson, responseBody);
    }

    private void waitForPermit() throws InterruptedException {
        rateLimiter.acquire();
    }

    private boolean shouldRetry(int statusCode, int attempt, int maxAttempts) {
        if (attempt >= maxAttempts - 1) {
            return false;
        }
        return statusCode == 429 || statusCode == 500 || statusCode == 502 || statusCode == 503 || statusCode == 504;
    }

    private long resolveRetryDelayMillis(long retryAfterMillis, int attempt) {
        if (retryAfterMillis > 0L) {
            return retryAfterMillis;
        }
        long base = Math.max(100L, config.getAiRetryBackoffMillis());
        long exponential = base * (1L << Math.min(attempt, 10));
        long jitter = ThreadLocalRandom.current().nextLong(Math.max(50L, base / 4L));
        return exponential + jitter;
    }

    private void sleepWithBackoff(long delayMillis) throws InterruptedException {
        if (delayMillis > 0L) {
            Thread.sleep(delayMillis);
        }
    }

    private long parseRetryAfterMillis(String retryAfter) {
        if (isEmpty(retryAfter)) {
            return -1L;
        }
        try {
            return Long.parseLong(retryAfter.trim()) * 1000L;
        } catch (NumberFormatException ignored) {
            return -1L;
        }
    }

    private List<Map<String, Object>> buildToolDefinitions(List<AgentTool> tools) {
        List<Map<String, Object>> definitions = new ArrayList<Map<String, Object>>();
        for (AgentTool tool : tools) {
            Map<String, Object> function = new LinkedHashMap<String, Object>();
            function.put("name", tool.getName());
            function.put("description", tool.getDescription());
            function.put("parameters", tool.getParametersSchema());

            Map<String, Object> wrapper = new LinkedHashMap<String, Object>();
            wrapper.put("type", "function");
            wrapper.put("function", function);
            definitions.add(wrapper);
        }
        return definitions;
    }

    private String readBody(InputStream inputStream) throws Exception {
        if (inputStream == null) {
            return "";
        }
        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = inputStream.read(buffer)) >= 0) {
                outputStream.write(buffer, 0, read);
            }
            return new String(outputStream.toByteArray(), StandardCharsets.UTF_8);
        } finally {
            inputStream.close();
        }
    }

    private boolean isEmpty(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String safeMessage(Exception exception) {
        return exception.getMessage() == null ? "<无详细信息>" : exception.getMessage();
    }

    private static final class ApiResponse {
        private final int statusCode;
        private final String body;
        private final long retryAfterMillis;

        private ApiResponse(int statusCode, String body, long retryAfterMillis) {
            this.statusCode = statusCode;
            this.body = body == null ? "" : body;
            this.retryAfterMillis = retryAfterMillis;
        }

        private boolean isSuccess() {
            return statusCode >= 200 && statusCode < 300;
        }
    }

    public static final class CompletionResponse {
        private final String content;
        private final List<ToolCall> toolCalls;
        private final String requestJson;
        private final String rawResponseJson;

        CompletionResponse(String content, List<ToolCall> toolCalls, String requestJson, String rawResponseJson) {
            this.content = content == null ? "" : content;
            this.toolCalls = toolCalls == null ? new ArrayList<ToolCall>() : toolCalls;
            this.requestJson = requestJson == null ? "" : requestJson;
            this.rawResponseJson = rawResponseJson == null ? "" : rawResponseJson;
        }

        public String getContent() {
            return content;
        }

        public List<ToolCall> getToolCalls() {
            return toolCalls;
        }

        public String getRequestJson() {
            return requestJson;
        }

        public String getRawResponseJson() {
            return rawResponseJson;
        }
    }

    public static final class ToolCall {
        private final String id;
        private final String name;
        private final String argumentsJson;

        ToolCall(String id, String name, String argumentsJson) {
            this.id = id == null ? "" : id;
            this.name = name == null ? "" : name;
            this.argumentsJson = argumentsJson == null ? "{}" : argumentsJson;
        }

        public String getId() {
            return id;
        }

        public String getName() {
            return name;
        }

        public String getArgumentsJson() {
            return argumentsJson;
        }
    }
}
