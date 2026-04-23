package com.aitest.plugin.core.http;

import com.aitest.plugin.core.model.EndpointTestConfig;
import com.aitest.plugin.core.model.HttpMultipartFilePart;
import com.aitest.plugin.core.model.HttpTestRequest;
import com.aitest.plugin.core.model.HttpTestResponse;

import java.io.ByteArrayOutputStream;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.HttpURLConnection;
import java.net.URI;
import java.net.URLEncoder;
import java.nio.charset.Charset;
import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

public final class HttpRequestExecutor {

    private final int connectTimeoutMillis;
    private final int timeoutMillis;

    public HttpRequestExecutor(int connectTimeoutMillis, int timeoutMillis) {
        this.connectTimeoutMillis = connectTimeoutMillis;
        this.timeoutMillis = timeoutMillis;
    }

    public HttpTestResponse execute(EndpointTestConfig config,
                                    String method,
                                    String path,
                                    Map<String, String> headers,
                                    Map<String, Object> queryParams,
                                    String body) throws Exception {
        byte[] requestBytes = body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8);
        return executeInternal(config, method, path, headers, queryParams, body, requestBytes);
    }

    public HttpTestResponse executeMultipart(EndpointTestConfig config,
                                             String method,
                                             String path,
                                             Map<String, String> headers,
                                             Map<String, Object> queryParams,
                                             Map<String, String> textParts,
                                             List<HttpMultipartFilePart> fileParts) throws Exception {
        String boundary = "----AiTestPlugin" + System.currentTimeMillis();
        byte[] requestBytes = buildMultipartBody(boundary, textParts, fileParts);
        Map<String, String> mergedHeaders = headers == null
            ? new LinkedHashMap<String, String>()
            : new LinkedHashMap<String, String>(headers);
        ensureContentTypeHeader(mergedHeaders, "multipart/form-data; boundary=" + boundary);
        String requestSummary = buildMultipartSummary(boundary, textParts, fileParts);
        return executeInternal(config, method, path, mergedHeaders, queryParams, requestSummary, requestBytes);
    }

    private HttpTestResponse executeInternal(EndpointTestConfig config,
                                             String method,
                                             String path,
                                             Map<String, String> headers,
                                             Map<String, Object> queryParams,
                                             String requestBodyText,
                                             byte[] requestBodyBytes) throws Exception {
        String url = buildUrl(config.getBaseUrl(), path, queryParams);
        Map<String, String> mergedHeaders = new LinkedHashMap<String, String>(config.getGlobalHeaders());
        if (headers != null) {
            mergedHeaders.putAll(headers);
        }

        HttpURLConnection connection = (HttpURLConnection) URI.create(url).toURL().openConnection();
        connection.setRequestMethod(method.toUpperCase());
        connection.setConnectTimeout(connectTimeoutMillis);
        connection.setReadTimeout(timeoutMillis);
        connection.setDoInput(true);

        boolean hasBody = requestBodyBytes != null && requestBodyBytes.length > 0;
        if (hasBody && !mergedHeaders.containsKey("Content-Type")) {
            mergedHeaders.put("Content-Type", "application/json");
        }
        for (Map.Entry<String, String> entry : mergedHeaders.entrySet()) {
            connection.setRequestProperty(entry.getKey(), entry.getValue());
        }
        if (hasBody) {
            connection.setDoOutput(true);
            OutputStream outputStream = connection.getOutputStream();
            try {
                outputStream.write(requestBodyBytes);
            } finally {
                outputStream.close();
            }
        }

        int statusCode = connection.getResponseCode();
        byte[] responseBodyBytes = readBodyBytes(statusCode >= 200 && statusCode < 400 ? connection.getInputStream() : connection.getErrorStream());
        String responseBody = decodeBody(responseBodyBytes, connection.getContentType());
        return new HttpTestResponse(
            new HttpTestRequest(method.toUpperCase(), url, mergedHeaders, requestBodyText),
            statusCode,
            connection.getHeaderFields(),
            responseBody,
            responseBodyBytes
        );
    }

    private byte[] buildMultipartBody(String boundary,
                                      Map<String, String> textParts,
                                      List<HttpMultipartFilePart> fileParts) throws Exception {
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        if (textParts != null) {
            for (Map.Entry<String, String> entry : textParts.entrySet()) {
                writeAscii(output, "--" + boundary + "\r\n");
                writeAscii(output, "Content-Disposition: form-data; name=\"" + escapeHeader(entry.getKey()) + "\"\r\n\r\n");
                output.write((entry.getValue() == null ? "" : entry.getValue()).getBytes(StandardCharsets.UTF_8));
                writeAscii(output, "\r\n");
            }
        }
        if (fileParts != null) {
            for (HttpMultipartFilePart filePart : fileParts) {
                if (filePart == null) {
                    continue;
                }
                writeAscii(output, "--" + boundary + "\r\n");
                writeAscii(
                    output,
                    "Content-Disposition: form-data; name=\"" + escapeHeader(filePart.getFieldName())
                        + "\"; filename=\"" + escapeHeader(filePart.getFileName()) + "\"\r\n"
                );
                writeAscii(output, "Content-Type: " + nonEmpty(filePart.getContentType(), "application/octet-stream") + "\r\n\r\n");
                output.write(filePart.getBytes());
                writeAscii(output, "\r\n");
            }
        }
        writeAscii(output, "--" + boundary + "--\r\n");
        return output.toByteArray();
    }

    private String buildMultipartSummary(String boundary,
                                         Map<String, String> textParts,
                                         List<HttpMultipartFilePart> fileParts) {
        StringBuilder builder = new StringBuilder();
        builder.append("multipart/form-data boundary=").append(boundary).append('\n');
        if (textParts != null && !textParts.isEmpty()) {
            builder.append("文本字段").append('\n');
            for (Map.Entry<String, String> entry : textParts.entrySet()) {
                builder.append(entry.getKey()).append('=').append(entry.getValue() == null ? "" : entry.getValue()).append('\n');
            }
        }
        if (fileParts != null && !fileParts.isEmpty()) {
            builder.append("文件字段").append('\n');
            for (HttpMultipartFilePart filePart : fileParts) {
                if (filePart == null) {
                    continue;
                }
                builder.append(filePart.getFieldName())
                    .append(" -> ")
                    .append(filePart.getFileName())
                    .append(" (")
                    .append(filePart.getBytes().length)
                    .append(" bytes, ")
                    .append(nonEmpty(filePart.getContentType(), "application/octet-stream"))
                    .append(')')
                    .append('\n');
            }
        }
        return builder.toString().trim();
    }

    private void ensureContentTypeHeader(Map<String, String> headers, String contentType) {
        for (String key : headers.keySet()) {
            if ("content-type".equalsIgnoreCase(key)) {
                return;
            }
        }
        headers.put("Content-Type", contentType);
    }

    private void writeAscii(ByteArrayOutputStream output, String text) throws Exception {
        output.write(text.getBytes(StandardCharsets.UTF_8));
    }

    private String escapeHeader(String value) {
        return nonEmpty(value, "").replace("\\", "\\\\").replace("\"", "\\\"");
    }

    private String nonEmpty(String value, String fallback) {
        return value == null || value.trim().isEmpty() ? fallback : value;
    }

    private String buildUrl(String baseUrl, String path, Map<String, Object> queryParams) {
        String normalizedBaseUrl = baseUrl == null ? "" : baseUrl.trim();
        String normalizedPath = normalizeRequestPath(normalizedBaseUrl, path);
        if (normalizedBaseUrl.endsWith("/") && normalizedPath.startsWith("/")) {
            normalizedBaseUrl = normalizedBaseUrl.substring(0, normalizedBaseUrl.length() - 1);
        } else if (!normalizedBaseUrl.endsWith("/") && !normalizedPath.startsWith("/")) {
            normalizedPath = "/" + normalizedPath;
        }

        StringBuilder builder = new StringBuilder(normalizedBaseUrl).append(normalizedPath);
        String queryString = buildQueryString(queryParams);
        if (!queryString.isEmpty()) {
            builder.append('?').append(queryString);
        }
        return builder.toString();
    }

    private String normalizeRequestPath(String baseUrl, String path) {
        String normalizedPath = normalizePath(path);
        String basePath = extractBasePath(baseUrl);
        if (basePath.isEmpty() || "/".equals(normalizedPath)) {
            return normalizedPath;
        }
        if (normalizedPath.equals(basePath)) {
            return "/";
        }
        String prefix = basePath + "/";
        if (normalizedPath.startsWith(prefix)) {
            String stripped = normalizedPath.substring(basePath.length());
            return stripped.isEmpty() ? "/" : stripped;
        }
        return normalizedPath;
    }

    private String extractBasePath(String baseUrl) {
        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            return "";
        }
        try {
            return normalizePath(URI.create(baseUrl.trim()).getPath());
        } catch (IllegalArgumentException exception) {
            return "";
        }
    }

    private String normalizePath(String path) {
        if (path == null || path.trim().isEmpty()) {
            return "/";
        }
        String normalized = path.trim().replaceAll("/+", "/");
        if (!normalized.startsWith("/")) {
            normalized = "/" + normalized;
        }
        if (normalized.length() > 1 && normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private String buildQueryString(Map<String, Object> queryParams) {
        if (queryParams == null || queryParams.isEmpty()) {
            return "";
        }
        StringBuilder builder = new StringBuilder();
        boolean first = true;
        for (Map.Entry<String, Object> entry : queryParams.entrySet()) {
            if (!first) {
                builder.append('&');
            }
            first = false;
            builder.append(encode(entry.getKey()))
                .append('=')
                .append(encode(entry.getValue() == null ? "" : String.valueOf(entry.getValue())));
        }
        return builder.toString();
    }

    private String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8");
        } catch (Exception exception) {
            throw new IllegalStateException("Failed to encode URL parameter", exception);
        }
    }

    private byte[] readBodyBytes(InputStream inputStream) throws Exception {
        if (inputStream == null) {
            return new byte[0];
        }
        try {
            ByteArrayOutputStream outputStream = new ByteArrayOutputStream();
            byte[] buffer = new byte[4096];
            int read;
            while ((read = inputStream.read(buffer)) >= 0) {
                outputStream.write(buffer, 0, read);
            }
            return outputStream.toByteArray();
        } finally {
            inputStream.close();
        }
    }

    private String decodeBody(byte[] bodyBytes, String contentType) {
        if (bodyBytes == null || bodyBytes.length == 0) {
            return "";
        }
        Charset charset = resolveCharset(contentType);
        return new String(bodyBytes, charset);
    }

    private Charset resolveCharset(String contentType) {
        if (contentType == null || contentType.trim().isEmpty()) {
            return StandardCharsets.UTF_8;
        }
        String[] parts = contentType.split(";");
        for (String part : parts) {
            String trimmed = part == null ? "" : part.trim();
            if (!trimmed.toLowerCase().startsWith("charset=")) {
                continue;
            }
            String charsetName = trimmed.substring("charset=".length()).trim();
            try {
                return Charset.forName(charsetName);
            } catch (Exception ignored) {
                return StandardCharsets.UTF_8;
            }
        }
        return StandardCharsets.UTF_8;
    }
}
