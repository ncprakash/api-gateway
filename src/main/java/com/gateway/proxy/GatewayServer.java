package com.gateway.proxy;

import com.gateway.loadbalancer.HealthChecker;
import com.gateway.loadbalancer.LeastConnectionsBalancer;
import com.gateway.loadbalancer.LoadBalancer;
import com.gateway.ratelimit.RateLimiter;
import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;

import java.io.IOException;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Set;
import java.util.concurrent.Executors;

public class GatewayServer {
    private static final List<String> BACKENDS = List.of(
            "http://localhost:9001",
            "http://localhost:9002",
            "http://localhost:9003");

    private static final HealthChecker health = new HealthChecker(BACKENDS);
    private static final LoadBalancer balancer = new LeastConnectionsBalancer(BACKENDS, health::isHealthy);

    // 5-request burst per client, then 1 request per second
    private static final RateLimiter limiter = new RateLimiter(5, 1);

    // Headers that belong to one connection only, or that HttpClient sets itself
    private static final Set<String> SKIP_HEADERS = Set.of(
            "host", "connection", "content-length", "transfer-encoding",
            "expect", "upgrade", "keep-alive");

    private static final HttpClient client = HttpClient.newBuilder()
            .version(HttpClient.Version.HTTP_1_1)
            .connectTimeout(Duration.ofSeconds(2))
            .build();

    public static void main(String[] args) throws IOException {
        HttpServer server = HttpServer.create(new InetSocketAddress(8080), 0);
        server.createContext("/", GatewayServer::handle);
        health.start(2000);                                              // check every 2 seconds
        server.setExecutor(Executors.newVirtualThreadPerTaskExecutor()); // one virtual thread per request
        server.start();
        System.out.println("Gateway listening on http://localhost:8080");
    }

    private static void handle(HttpExchange exchange) throws IOException {
        String method = exchange.getRequestMethod();
        String uri = exchange.getRequestURI().toString();
        String clientIp = exchange.getRemoteAddress().getAddress().getHostAddress();

        // 0. Rate limit first: reject before doing any expensive work
        if (!limiter.allow(clientIp)) {
            System.out.println("429 " + method + " " + uri + " from " + clientIp);
            exchange.getResponseHeaders().set("Retry-After", "1");
            sendText(exchange, 429, "Too Many Requests: slow down\n");
            return;
        }

        String backend = balancer.next();
        if (backend == null) {
            sendText(exchange, 503, "Service Unavailable: no healthy backends\n");
            return;
        }
        System.out.println("-> " + method + " " + uri + " from " + clientIp + " => " + backend);

        try {
            // 1. Build the request to the backend (same method, path, headers, body)
            byte[] requestBody = exchange.getRequestBody().readAllBytes();
            HttpRequest.Builder builder = HttpRequest.newBuilder()
                    .uri(URI.create(backend + uri))
                    .timeout(Duration.ofSeconds(5))
                    .method(method, requestBody.length == 0
                            ? HttpRequest.BodyPublishers.noBody()
                            : HttpRequest.BodyPublishers.ofByteArray(requestBody));

            exchange.getRequestHeaders().forEach((name, values) -> {
                if (!SKIP_HEADERS.contains(name.toLowerCase())) {
                    values.forEach(value -> builder.header(name, value));
                }
            });

            // 2. Send it and wait for the backend's reply
            HttpResponse<byte[]> response;
            try {
                response = client.send(builder.build(), HttpResponse.BodyHandlers.ofByteArray());
            } catch (IOException | InterruptedException e) {
                if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                sendText(exchange, 502, "Bad Gateway: " + backend + " unreachable\n");
                return;
            }

            // 3. Copy the backend's status, headers and body back to the client
            response.headers().map().forEach((name, values) -> {
                if (!SKIP_HEADERS.contains(name.toLowerCase())) {
                    exchange.getResponseHeaders().put(name, values);
                }
            });
            byte[] body = response.body();
            exchange.sendResponseHeaders(response.statusCode(), body.length == 0 ? -1 : body.length);
            try (OutputStream out = exchange.getResponseBody()) {
                out.write(body);
            }
        } finally {
            balancer.release(backend);   // always runs: success, 502, or exception
        }
    }

    private static void sendText(HttpExchange exchange, int status, String text) throws IOException {
        byte[] bytes = text.getBytes(StandardCharsets.UTF_8);
        exchange.getResponseHeaders().set("Content-Type", "text/plain; charset=utf-8");
        exchange.sendResponseHeaders(status, bytes.length);
        try (OutputStream out = exchange.getResponseBody()) {
            out.write(bytes);
        }
    }
}