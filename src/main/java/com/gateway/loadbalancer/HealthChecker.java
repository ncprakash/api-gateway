package com.gateway.loadbalancer;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

public class HealthChecker {
    private final List<String> backends;
    private final Set<String> healthy = ConcurrentHashMap.newKeySet();
    private final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(1))
            .build();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();

    public HealthChecker(List<String> backends) {
        this.backends = List.copyOf(backends);
        healthy.addAll(this.backends);           // assume healthy until a check says otherwise
    }

    public void start(long intervalMillis) {
        scheduler.scheduleAtFixedRate(this::checkAll, 0, intervalMillis, TimeUnit.MILLISECONDS);
    }

    public boolean isHealthy(String backend) {
        return healthy.contains(backend);
    }

    private void checkAll() {
        try {
            for (String backend : backends) {
                boolean up = ping(backend);
                if (up && healthy.add(backend)) {
                    System.out.println("[health] " + backend + " is UP again");
                } else if (!up && healthy.remove(backend)) {
                    System.out.println("[health] " + backend + " is DOWN");
                }
            }
        } catch (RuntimeException e) {
            // never let an exception escape: it would silently stop all future checks
            System.out.println("[health] check failed: " + e);
        }
    }

    private boolean ping(String backend) {
        try {
            HttpRequest request = HttpRequest.newBuilder(URI.create(backend + "/health"))
                    .timeout(Duration.ofSeconds(1))
                    .GET()
                    .build();
            int status = client.send(request, HttpResponse.BodyHandlers.discarding()).statusCode();
            return status >= 200 && status < 300;
        } catch (IOException | InterruptedException e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            return false;
        }
    }
}