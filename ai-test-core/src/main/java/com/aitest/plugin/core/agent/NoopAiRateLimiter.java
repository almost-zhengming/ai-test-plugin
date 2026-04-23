package com.aitest.plugin.core.agent;

public final class NoopAiRateLimiter implements AiRateLimiter {

    public static final NoopAiRateLimiter INSTANCE = new NoopAiRateLimiter();

    private NoopAiRateLimiter() {
    }

    @Override
    public void acquire() {
    }
}
