package com.aitest.plugin.idea;

import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.URL;
import java.util.ArrayList;
import java.util.List;

final class ServicePrecheckRunner {

    private static final int TCP_RETRY_COUNT = 4;
    private static final long TCP_RETRY_INTERVAL_MILLIS = 500L;

    private final int tcpTimeoutMillis;
    private final int httpTimeoutMillis;

    ServicePrecheckRunner() {
        this(3_000, 3_000);
    }

    ServicePrecheckRunner(int tcpTimeoutMillis, int httpTimeoutMillis) {
        this.tcpTimeoutMillis = tcpTimeoutMillis <= 0 ? 3_000 : tcpTimeoutMillis;
        this.httpTimeoutMillis = httpTimeoutMillis <= 0 ? 3_000 : httpTimeoutMillis;
    }

    ServicePrecheckResult run(String baseUrl, IdeaServiceConfig serviceConfig) {
        List<String> logs = new ArrayList<String>();
        URI baseUri = parseBaseUri(baseUrl);
        if (baseUri == null || isBlank(baseUri.getHost())) {
            logs.add("预检失败: Base URL 无法解析");
            return new ServicePrecheckResult(
                false,
                ServicePrecheckResult.Decision.CONFIRM,
                PluginStatus.SERVICE_BASE_URL_INVALID,
                "Base URL 无法解析，请检查后重试",
                logs
            );
        }

        String host = baseUri.getHost();
        int port = resolvePort(baseUri);
        logs.add("预检: 开始检测 " + host + ":" + port);
        String tcpError = testTcp(host, port);
        if (tcpError != null) {
            logs.add("预检失败: TCP 连通性检测失败 - " + tcpError);
            return new ServicePrecheckResult(
                false,
                ServicePrecheckResult.Decision.CONFIRM,
                PluginStatus.SERVICE_TCP_FAILED,
                "服务 TCP 检测失败: " + tcpError,
                logs
            );
        }
        logs.add("预检成功: TCP 连接正常");

        URI healthUri = buildHealthUri(baseUri, serviceConfig);
        HttpProbeResult healthResult = probe(healthUri);
        if (healthResult.success) {
            logs.add("预检成功: /actuator/health 返回 " + healthResult.statusCode);
            return new ServicePrecheckResult(
                true,
                ServicePrecheckResult.Decision.CONTINUE,
                PluginStatus.SERVICE_HEALTHCHECK_PASSED,
                "服务健康检查通过",
                logs
            );
        }
        if (healthResult.statusCode == 401 || healthResult.statusCode == 403) {
            logs.add("预检成功: /actuator/health 返回 " + healthResult.statusCode + "，服务已启动但启用了鉴权");
            return new ServicePrecheckResult(
                true,
                ServicePrecheckResult.Decision.CONTINUE,
                PluginStatus.SERVICE_ACTUATOR_AUTH,
                "服务可达，Actuator 需要鉴权",
                logs
            );
        }
        if (healthResult.statusCode == 404) {
            logs.add("预检提示: /actuator/health 返回 404，降级检测根路径");
        } else if (healthResult.statusCode > 0) {
            logs.add("预检提示: /actuator/health 返回 " + healthResult.statusCode + "，降级检测根路径");
        } else if (!isBlank(healthResult.errorMessage)) {
            logs.add("预检提示: /actuator/health 请求失败 - " + healthResult.errorMessage + "，降级检测根路径");
        }

        HttpProbeResult rootResult = probe(baseUri);
        if (rootResult.statusCode > 0) {
            logs.add("预检成功: 根路径返回 " + rootResult.statusCode);
            return new ServicePrecheckResult(
                true,
                ServicePrecheckResult.Decision.CONTINUE,
                PluginStatus.SERVICE_ROOT_REACHABLE,
                "服务根路径可达",
                logs
            );
        }

        String failureMessage = !isBlank(rootResult.errorMessage)
            ? rootResult.errorMessage
            : (!isBlank(healthResult.errorMessage) ? healthResult.errorMessage : "未获得有效 HTTP 响应");
        logs.add("预检失败: 根路径请求失败 - " + failureMessage);
        return new ServicePrecheckResult(
            false,
            ServicePrecheckResult.Decision.CONFIRM,
            PluginStatus.SERVICE_PRECHECK_NOT_PASSED,
            "服务预检未通过: " + failureMessage,
            logs
        );
    }

    private URI parseBaseUri(String baseUrl) {
        if (isBlank(baseUrl)) {
            return null;
        }
        try {
            return URI.create(baseUrl.trim());
        } catch (IllegalArgumentException exception) {
            return null;
        }
    }

    private URI buildHealthUri(URI baseUri, IdeaServiceConfig serviceConfig) {
        try {
            String scheme = isBlank(baseUri.getScheme()) ? "http" : baseUri.getScheme();
            String host = baseUri.getHost();
            int port = resolvePort(baseUri);
            String path = normalizePath(baseUri.getPath()) + "/actuator/health";
            if (serviceConfig != null && !isBlank(serviceConfig.getManagementPort())) {
                try {
                    port = Integer.parseInt(serviceConfig.getManagementPort());
                    path = "/actuator/health";
                } catch (NumberFormatException ignore) {
                }
            }
            return new URI(scheme, null, host, port, path, null, null);
        } catch (Exception exception) {
            return baseUri;
        }
    }

    private HttpProbeResult probe(URI uri) {
        HttpURLConnection connection = null;
        try {
            URL url = uri.toURL();
            connection = (HttpURLConnection) url.openConnection();
            connection.setRequestMethod("GET");
            connection.setConnectTimeout(httpTimeoutMillis);
            connection.setReadTimeout(httpTimeoutMillis);
            connection.setInstanceFollowRedirects(false);
            int statusCode = connection.getResponseCode();
            drain(connection);
            return new HttpProbeResult(statusCode >= 200 && statusCode < 300, statusCode, "");
        } catch (Exception exception) {
            return new HttpProbeResult(false, -1, exception.getClass().getSimpleName() + ": " + safeMessage(exception));
        } finally {
            if (connection != null) {
                connection.disconnect();
            }
        }
    }

    private String testTcp(String host, int port) {
        String lastError = null;
        for (int attempt = 1; attempt <= TCP_RETRY_COUNT; attempt++) {
            Socket socket = new Socket();
            try {
                socket.connect(new InetSocketAddress(host, port), tcpTimeoutMillis);
                return null;
            } catch (Exception exception) {
                lastError = exception.getClass().getSimpleName() + ": " + safeMessage(exception);
                if (attempt < TCP_RETRY_COUNT) {
                    sleepQuietly(TCP_RETRY_INTERVAL_MILLIS);
                }
            } finally {
                try {
                    socket.close();
                } catch (Exception ignore) {
                }
            }
        }
        return lastError == null ? "未知 TCP 错误" : lastError;
    }

    private void sleepQuietly(long millis) {
        try {
            Thread.sleep(millis);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }

    private int resolvePort(URI uri) {
        if (uri.getPort() > 0) {
            return uri.getPort();
        }
        return "https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80;
    }

    private String normalizePath(String path) {
        if (isBlank(path) || "/".equals(path)) {
            return "";
        }
        String normalized = path.startsWith("/") ? path : ("/" + path);
        if (normalized.endsWith("/")) {
            normalized = normalized.substring(0, normalized.length() - 1);
        }
        return normalized;
    }

    private void drain(HttpURLConnection connection) {
        InputStream inputStream = null;
        try {
            inputStream = connection.getInputStream();
        } catch (Exception ignore) {
            try {
                inputStream = connection.getErrorStream();
            } catch (Exception ignored) {
                inputStream = null;
            }
        }
        if (inputStream == null) {
            return;
        }
        try {
            byte[] buffer = new byte[256];
            while (inputStream.read(buffer) >= 0) {
            }
        } catch (Exception ignore) {
        } finally {
            try {
                inputStream.close();
            } catch (Exception ignore) {
            }
        }
    }

    private String safeMessage(Throwable throwable) {
        return throwable.getMessage() == null ? "<无详细信息>" : throwable.getMessage();
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private static final class HttpProbeResult {
        private final boolean success;
        private final int statusCode;
        private final String errorMessage;

        private HttpProbeResult(boolean success, int statusCode, String errorMessage) {
            this.success = success;
            this.statusCode = statusCode;
            this.errorMessage = errorMessage == null ? "" : errorMessage;
        }
    }
}
