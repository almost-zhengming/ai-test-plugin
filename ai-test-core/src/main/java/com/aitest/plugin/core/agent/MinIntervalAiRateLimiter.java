package com.aitest.plugin.core.agent;

public final class MinIntervalAiRateLimiter implements AiRateLimiter {

    private final long minIntervalMillis;
    private long nextAllowedAt;

    public MinIntervalAiRateLimiter(int requestsPerMinute) {
        this.minIntervalMillis = requestsPerMinute <= 0
            ? 0L
            : Math.max(1L, (long) Math.ceil(60_000d / (double) requestsPerMinute));
        this.nextAllowedAt = 0L;
    }

    @Override
    public void acquire() throws InterruptedException {
        if (minIntervalMillis <= 0L) {
            return;
        }
        long waitMillis;
        synchronized (this) {
            long now = System.currentTimeMillis();
            waitMillis = Math.max(0L, nextAllowedAt - now);
            long base = Math.max(now, nextAllowedAt);
            nextAllowedAt = base + minIntervalMillis;
        }
        if (waitMillis > 0L) {
            Thread.sleep(waitMillis);
        }
    }
}
