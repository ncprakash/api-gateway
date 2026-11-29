package com.gateway.loadbalancer;

public interface LoadBalancer {
        String next();
        default void release(String backend) {}
}
