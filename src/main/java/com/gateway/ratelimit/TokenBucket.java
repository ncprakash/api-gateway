package com.gateway.ratelimit;

public class TokenBucket {
    private final long capacity;
    private final double refillPerNano;
    private double token;
    private long lastRefillNanos;
    public TokenBucket(long capacity,double refillPerNano){
        this.capacity=capacity;
        this.refillPerNano=refillPerNano/1_000_000_000.0;
        this.token=capacity;
        this.lastRefillNanos=System.nanoTime();
    }
    public synchronized boolean tryConsume(){
        refill();
        if(token >=1){
            token-=1;
            return true;
        }
        return false;
    }
    private void refill() {
        long now = System.nanoTime();
        double earned = (now - lastRefillNanos) * refillPerNano;
        token = Math.min(capacity, token + earned);
        lastRefillNanos = now;
    }
}

