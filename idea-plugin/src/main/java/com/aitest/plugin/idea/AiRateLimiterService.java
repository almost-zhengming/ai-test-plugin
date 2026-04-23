package com.aitest.plugin.idea;

import com.aitest.plugin.core.agent.AiRateLimiter;
import com.aitest.plugin.core.agent.MinIntervalAiRateLimiter;
import com.aitest.plugin.core.agent.NoopAiRateLimiter;
import com.aitest.plugin.core.model.AiAgentConfig;
import com.intellij.openapi.components.Service;
import com.intellij.openapi.project.Project;

import java.util.LinkedHashMap;
import java.util.Map;

@Service(Service.Level.PROJECT)
final class AiRateLimiterService {

    private final Map<String, LimiterHolder> limiters = new LinkedHashMap<String, LimiterHolder>();

    static AiRateLimiterService getInstance(Project project) {
        return project.getService(AiRateLimiterService.class);
    }

    synchronized AiRateLimiter getLimiter(AiAgentConfig config) {
        if (config == null || config.getAiRequestsPerMinute() <= 0) {
            return NoopAiRateLimiter.INSTANCE;
        }
        String key = buildKey(config);
        LimiterHolder existing = limiters.get(key);
        if (existing != null && existing.requestsPerMinute == config.getAiRequestsPerMinute()) {
            return existing.rateLimiter;
        }
        AiRateLimiter limiter = new MinIntervalAiRateLimiter(config.getAiRequestsPerMinute());
        limiters.put(key, new LimiterHolder(config.getAiRequestsPerMinute(), limiter));
        return limiter;
    }

    private String buildKey(AiAgentConfig config) {
        return safe(config.getBaseUrl()) + "|" + safe(config.getModel()) + "|" + Integer.toHexString(safe(config.getApiKey()).hashCode());
    }

    private String safe(String value) {
        return value == null ? "" : value.trim();
    }

    private static final class LimiterHolder {
        private final int requestsPerMinute;
        private final AiRateLimiter rateLimiter;

        private LimiterHolder(int requestsPerMinute, AiRateLimiter rateLimiter) {
            this.requestsPerMinute = requestsPerMinute;
            this.rateLimiter = rateLimiter;
        }
    }
}
