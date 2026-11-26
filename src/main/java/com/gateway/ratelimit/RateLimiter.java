package com.gateway.ratelimit;

import java.util.concurrent.ConcurrentHashMap;

public class RateLimiter {
    private final ConcurrentHashMap<String, TokenBucket> buckets = new ConcurrentHashMap<>();
    private final long capacity;
    private final double refillPerSecond;

    public RateLimiter(long capacity, double refillPerSecond) {
        this.capacity = capacity;
        this.refillPerSecond = refillPerSecond;
    }

    public boolean allow(String clientId) {
        return buckets
                .computeIfAbsent(clientId, id -> new TokenBucket(capacity, refillPerSecond))
                .tryConsume();
    }
}