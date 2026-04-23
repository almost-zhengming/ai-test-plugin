package com.aitest.plugin.idea;

import com.intellij.execution.ExecutionListener;
import com.intellij.execution.ExecutionManager;
import com.intellij.execution.runners.ExecutionEnvironment;
import com.intellij.execution.process.ProcessEvent;
import com.intellij.execution.process.ProcessHandler;
import com.intellij.execution.process.ProcessListener;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.project.Project;
import com.intellij.openapi.util.Key;
import com.intellij.util.concurrency.AppExecutorUtil;
import com.intellij.util.messages.Topic;

import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.file.Paths;
import java.net.URI;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service(Service.Level.PROJECT)
public final class ServiceStatusTracker {

    interface Listener {
        void statusChanged(Snapshot snapshot);
    }

    static final Topic<Listener> TOPIC = Topic.create("AI Test Service Status", Listener.class);
    private static final int AUTO_DETECT_ATTEMPTS = 20;
    private static final int AUTO_DETECT_INTERVAL_MILLIS = 1000;
    private static final int AUTO_DETECT_TCP_TIMEOUT_MILLIS = 800;

    private static final List<Pattern> PORT_PATTERNS = Collections.unmodifiableList(Arrays.asList(
        Pattern.compile("port\\(s\\):\\s*(\\d+)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("port\\s+(\\d+)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("started on port\\s*(\\d+)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("Tomcat initialized with port\\(s\\):\\s*(\\d+)", Pattern.CASE_INSENSITIVE),
        Pattern.compile("Netty started on port\\s*(\\d+)", Pattern.CASE_INSENSITIVE)
    ));

    private final Project project;
    private volatile Snapshot snapshot = Snapshot.unavailable(PluginStatus.SERVICE_STATUS_UNKNOWN, "");
    private volatile ProcessHandler trackedHandler;

    public static ServiceStatusTracker getInstance(Project project) {
        return project.getService(ServiceStatusTracker.class);
    }

    public ServiceStatusTracker(Project project) {
        this.project = project;
        project.getMessageBus().connect().subscribe(ExecutionManager.EXECUTION_TOPIC, new ExecutionListener() {
            @Override
            public void processStarted(String executorId, ExecutionEnvironment env, ProcessHandler handler) {
                if (handler == null) {
                    return;
                }
                trackedHandler = handler;
                markUnavailable(PluginStatus.SERVICE_STATUS_STARTING, "检测到服务进程启动，等待端口就绪");
                scheduleReachabilityDetection(handler);
                handler.addProcessListener(new ProcessListener() {
                    @Override
                    public void onTextAvailable(ProcessEvent event, Key outputType) {
                        String text = event == null ? "" : event.getText();
                        int port = extractPort(text);
                        if (port > 0) {
                            trackedHandler = handler;
                            markAvailable("localhost", port, PluginStatus.SERVICE_STATUS_RUNNING, "IDEA 进程已启动");
                        }
                    }

                    @Override
                    public void processTerminated(ProcessEvent event) {
                        if (handler == trackedHandler) {
                            trackedHandler = null;
                            markUnavailable(PluginStatus.SERVICE_STATUS_STOPPED, "");
                        }
                    }
                });
            }
        });
    }

    Snapshot getSnapshot() {
        return snapshot;
    }

    void markAvailable(String baseUrl, PluginStatus status, String summary) {
        ParsedAddress address = parseAddress(baseUrl);
        updateSnapshot(Snapshot.available(address.host, address.port, status, summary));
    }

    void markAvailable(String host, int port, PluginStatus status, String summary) {
        updateSnapshot(Snapshot.available(host, port, status, summary));
    }

    void markUnavailable(PluginStatus status, String summary) {
        updateSnapshot(Snapshot.unavailable(status, summary));
    }

    private void updateSnapshot(Snapshot next) {
        snapshot = next == null ? Snapshot.unavailable(PluginStatus.SERVICE_STATUS_UNKNOWN, "") : next;
        project.getMessageBus().syncPublisher(TOPIC).statusChanged(snapshot);
    }

    private void scheduleReachabilityDetection(ProcessHandler handler) {
        AppExecutorUtil.getAppExecutorService().execute(new Runnable() {
            @Override
            public void run() {
                Set<String> candidates = resolveCandidateBaseUrls();
                if (candidates.isEmpty()) {
                    return;
                }
                for (int attempt = 0; attempt < AUTO_DETECT_ATTEMPTS; attempt++) {
                    if (handler != trackedHandler || handler.isProcessTerminated()) {
                        return;
                    }
                    for (String baseUrl : candidates) {
                        ParsedAddress address = parseAddress(baseUrl);
                        if (address.port <= 0 || address.host.isEmpty()) {
                            continue;
                        }
                        if (testTcp(address.host, address.port)) {
                            markAvailable(baseUrl, PluginStatus.SERVICE_STATUS_RUNNING, "检测到服务端口已就绪");
                            return;
                        }
                    }
                    try {
                        Thread.sleep(AUTO_DETECT_INTERVAL_MILLIS);
                    } catch (InterruptedException exception) {
                        Thread.currentThread().interrupt();
                        return;
                    }
                }
            }
        });
    }

    private Set<String> resolveCandidateBaseUrls() {
        LinkedHashSet<String> candidates = new LinkedHashSet<String>();
        PluginSettingsService settingsService = PluginSettingsService.getInstance(project);
        if (settingsService != null) {
            PluginSettingsService.PluginSettingsSnapshot snapshot = settingsService.snapshot();
            if (snapshot != null && snapshot.getBaseUrl() != null && !snapshot.getBaseUrl().trim().isEmpty()) {
                candidates.add(snapshot.getBaseUrl().trim());
            }
        }
        try {
            if (project.getBasePath() != null) {
                IdeaServiceConfig config = new PsiConfigReader(project, Paths.get(project.getBasePath())).read();
                if (config != null && config.hasInferredBaseUrl()) {
                    candidates.add(config.getInferredBaseUrl());
                }
            }
        } catch (Exception ignore) {
        }
        return candidates;
    }

    private int extractPort(String text) {
        if (text == null || text.trim().isEmpty()) {
            return -1;
        }
        for (Pattern pattern : PORT_PATTERNS) {
            Matcher matcher = pattern.matcher(text);
            if (matcher.find()) {
                try {
                    return Integer.parseInt(matcher.group(1));
                } catch (NumberFormatException ignore) {
                    return -1;
                }
            }
        }
        return -1;
    }

    private ParsedAddress parseAddress(String baseUrl) {
        if (baseUrl == null || baseUrl.trim().isEmpty()) {
            return new ParsedAddress("", -1);
        }
        try {
            URI uri = URI.create(baseUrl.trim());
            String host = uri.getHost() == null ? "" : uri.getHost().trim();
            int port = uri.getPort() > 0 ? uri.getPort() : ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80);
            return new ParsedAddress(host, port);
        } catch (IllegalArgumentException exception) {
            return new ParsedAddress("", -1);
        }
    }

    private boolean testTcp(String host, int port) {
        Socket socket = new Socket();
        try {
            socket.connect(new InetSocketAddress(host, port), AUTO_DETECT_TCP_TIMEOUT_MILLIS);
            return true;
        } catch (Exception exception) {
            return false;
        } finally {
            try {
                socket.close();
            } catch (Exception ignore) {
            }
        }
    }

    static final class Snapshot {
        private final boolean available;
        private final PluginStatus status;
        private final String host;
        private final int port;
        private final String summary;

        private Snapshot(boolean available, PluginStatus status, String host, int port, String summary) {
            this.available = available;
            this.status = status == null ? PluginStatus.SERVICE_STATUS_UNKNOWN : status;
            this.host = host == null ? "" : host.trim();
            this.port = port;
            this.summary = summary == null ? "" : summary.trim();
        }

        static Snapshot available(String host, int port, PluginStatus status, String summary) {
            return new Snapshot(true, status, host, port, summary);
        }

        static Snapshot unavailable(PluginStatus status, String summary) {
            return new Snapshot(false, status, "", -1, summary);
        }

        boolean isAvailable() {
            return available;
        }

        PluginStatus getStatus() {
            return status;
        }

        String getHost() {
            return host;
        }

        int getPort() {
            return port;
        }

        String getSummary() {
            return summary;
        }

        String getIndicatorText() {
            if (available) {
                if (!host.isEmpty() && port > 0) {
                    return status.displayMessage() + " (" + host + ":" + port + ")";
                }
                return status.displayMessage();
            }
            return summary.isEmpty() ? status.displayMessage() : summary;
        }

        boolean matchesBaseUrl(String baseUrl) {
            if (!available) {
                return false;
            }
            if (baseUrl == null || baseUrl.trim().isEmpty()) {
                return false;
            }
            try {
                URI uri = URI.create(baseUrl.trim());
                String targetHost = uri.getHost() == null ? "" : uri.getHost().trim();
                int targetPort = uri.getPort() > 0 ? uri.getPort() : ("https".equalsIgnoreCase(uri.getScheme()) ? 443 : 80);
                return hostMatches(targetHost) && targetPort == port;
            } catch (IllegalArgumentException exception) {
                return false;
            }
        }

        private boolean hostMatches(String targetHost) {
            if (host.equalsIgnoreCase(targetHost)) {
                return true;
            }
            boolean localLeft = isLocal(host);
            boolean localRight = isLocal(targetHost);
            return localLeft && localRight;
        }

        private boolean isLocal(String value) {
            return "localhost".equalsIgnoreCase(value)
                || "127.0.0.1".equals(value)
                || "0.0.0.0".equals(value);
        }
    }

    private static final class ParsedAddress {
        private final String host;
        private final int port;

        private ParsedAddress(String host, int port) {
            this.host = host == null ? "" : host;
            this.port = port;
        }
    }
}
