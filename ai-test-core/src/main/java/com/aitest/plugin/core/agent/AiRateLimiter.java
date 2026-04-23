package com.aitest.plugin.core.agent;

public interface AiRateLimiter {

    void acquire() throws InterruptedException;
}
