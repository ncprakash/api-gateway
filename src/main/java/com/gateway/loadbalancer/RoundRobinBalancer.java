package com.gateway.loadbalancer;

import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

public class RoundRobinBalancer implements LoadBalancer {
    private final List<String> backends;
    private final Predicate<String> isHealthy;
    private final AtomicInteger counter = new AtomicInteger(0);

    public RoundRobinBalancer(List<String> backends) {
        this(backends, backend -> true);          // no health info: treat all as healthy
    }

    public RoundRobinBalancer(List<String> backends, Predicate<String> isHealthy) {
        if (backends.isEmpty()) {
            throw new IllegalArgumentException("need at least one backend");
        }
        this.backends = List.copyOf(backends);
        this.isHealthy = isHealthy;
    }

    @Override
    public String next() {
        // try each backend at most once, skipping unhealthy ones
        for (int attempt = 0; attempt < backends.size(); attempt++) {
            int i = Math.floorMod(counter.getAndIncrement(), backends.size());
            String candidate = backends.get(i);
            if (isHealthy.test(candidate)) {
                return candidate;
            }
        }
        return null;                              // every backend is down
    }
}