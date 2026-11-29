package com.gateway.loadbalancer;

import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Predicate;

public class LeastConnectionsBalancer implements LoadBalancer {
    private final List<String> backends;
    private final Predicate<String> isHealthy;
    private final Map<String, AtomicInteger> active = new ConcurrentHashMap<>();

    public LeastConnectionsBalancer(List<String> backends) {
        this(backends, backend -> true);
    }

    public LeastConnectionsBalancer(List<String> backends, Predicate<String> isHealthy) {
        if (backends.isEmpty()) {
            throw new IllegalArgumentException("need at least one backend");
        }
        this.backends = List.copyOf(backends);
        this.isHealthy = isHealthy;
        for (String backend : this.backends) {
            active.put(backend, new AtomicInteger(0));
        }
    }
    @Override
    public synchronized  String next(){
        String best= null;
        int fewest= Integer.MAX_VALUE;
        for(String backend:backends){
            if(!isHealthy.test(backend)) continue;
            int count=active.get(backend).get();
            if(count<fewest){
                fewest=count;
                best=backend;
            }
        }
        if(best!=null){
            active.get(best).incrementAndGet();
        }
        return best;
    }
    @Override
    public void release(String backend){
        active.get(backend).decrementAndGet();
    }
    public int activeCount(String backend){
        return active.get(backend).get();
    }

}
