package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Arrays;

public final class HttpTestResponse {

    private final HttpTestRequest request;
    private final int statusCode;
    private final Map<String, List<String>> headers;
    private final String body;
    private final byte[] bodyBytes;

    public HttpTestResponse(HttpTestRequest request,
                            int statusCode,
                            Map<String, List<String>> headers,
                            String body,
                            byte[] bodyBytes) {
        this.request = request;
        this.statusCode = statusCode;
        this.headers = headers == null
            ? Collections.<String, List<String>>emptyMap()
            : Collections.unmodifiableMap(new LinkedHashMap<String, List<String>>(headers));
        this.body = body == null ? "" : body;
        this.bodyBytes = bodyBytes == null ? new byte[0] : Arrays.copyOf(bodyBytes, bodyBytes.length);
    }

    public HttpTestRequest getRequest() {
        return request;
    }

    public int getStatusCode() {
        return statusCode;
    }

    public Map<String, List<String>> getHeaders() {
        return headers;
    }

    public String getBody() {
        return body;
    }

    public byte[] getBodyBytes() {
        return Arrays.copyOf(bodyBytes, bodyBytes.length);
    }
}
