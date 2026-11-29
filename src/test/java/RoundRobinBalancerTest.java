

import com.gateway.loadbalancer.LoadBalancer;
import com.gateway.loadbalancer.RoundRobinBalancer;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

class RoundRobinBalancerTest {

    @Test
    void rotatesInOrderAndWrapsAround() {
        LoadBalancer lb = new RoundRobinBalancer(List.of("A", "B", "C"));
        assertEquals("A", lb.next());
        assertEquals("C", lb.next());
        assertEquals("B", lb.next());
        assertEquals("C", lb.next());
        assertEquals("A", lb.next());   // wraps around
    }

    @Test
    void spreadsEvenlyUnderConcurrency() throws Exception {
        LoadBalancer lb = new RoundRobinBalancer(List.of("A", "B", "C"));
        ConcurrentHashMap<String, Integer> counts = new ConcurrentHashMap<>();
        ExecutorService pool = Executors.newFixedThreadPool(50);

        for (int i = 0; i < 300; i++) {
            pool.submit(() -> counts.merge(lb.next(), 1, Integer::sum));
        }
        pool.shutdown();
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS));

        assertEquals(100, counts.get("A"));
        assertEquals(100, counts.get("B"));
        assertEquals(100, counts.get("C"));
    }

    @Test
    void rejectsEmptyBackendList() {
        assertThrows(IllegalArgumentException.class, () -> new RoundRobinBalancer(List.of()));
    }
    @Test
    void skipsUnhealthyBackends() {
        LoadBalancer lb = new RoundRobinBalancer(List.of("A", "B", "C"), b -> !b.equals("B"));
        assertEquals("A", lb.next());
        assertEquals("C", lb.next());   // B skipped
        assertEquals("A", lb.next());
        assertEquals("C", lb.next());
    }

    @Test
    void returnsNullWhenAllBackendsAreDown() {
        LoadBalancer lb = new RoundRobinBalancer(List.of("A", "B", "C"), b -> false);
        assertNull(lb.next());
    }
}