package com.aitest.plugin.core.model;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

public final class HttpTestRequest {

    private final String method;
    private final String url;
    private final Map<String, String> headers;
    private final String body;

    public HttpTestRequest(String method,
                           String url,
                           Map<String, String> headers,
                           String body) {
        this.method = method == null ? "" : method.trim();
        this.url = url == null ? "" : url.trim();
        this.headers = headers == null
            ? Collections.<String, String>emptyMap()
            : Collections.unmodifiableMap(new LinkedHashMap<String, String>(headers));
        this.body = body == null ? "" : body;
    }

    public String getMethod() {
        return method;
    }

    public String getUrl() {
        return url;
    }

    public Map<String, String> getHeaders() {
        return headers;
    }

    public String getBody() {
        return body;
    }
}
