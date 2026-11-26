package com.gateway.ratelimit;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
public class TokenBucketTest {
    @Test
    void allowsBurstUpToCapacity(){
        TokenBucket bucket= new TokenBucket(5,1);
        for(int i=0;i<5;i++){
            assertTrue(bucket.tryConsume(),"request"+(i+1)+"should pass");
        }
        assertFalse(bucket.tryConsume(),"6th request shd be rejected");
    }
    @Test
    void eachClientHasItsOwnBucket() {
        RateLimiter limiter = new RateLimiter(2, 0);
        assertTrue(limiter.allow("alice"));
        assertTrue(limiter.allow("alice"));
        assertTrue(limiter.allow("alice"));
        assertFalse(limiter.allow("alice"));   // alice is out
        assertTrue(limiter.allow("bob"));
    }
    @Test
    void exactlyCapacityPassUnderConcurrency() throws Exception {
        TokenBucket bucket = new TokenBucket(50, 0);   // 50 tokens, no refill
        AtomicInteger allowed = new AtomicInteger();
        CountDownLatch startGun = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(100);

        for (int i = 0; i < 100; i++) {
            pool.submit(() -> {
                startGun.await();                      // line up
                if (bucket.tryConsume()) allowed.incrementAndGet();
                return null;
            });
        }

        startGun.countDown();                          // 🔫 all 100 go at once
        pool.shutdown();                               // no new tasks
        assertTrue(pool.awaitTermination(5, TimeUnit.SECONDS)); // wait for all to finish

        assertEquals(50, allowed.get());
    }
    @Test
    void refillsOverTime() throws InterruptedException {
        TokenBucket bucket = new TokenBucket(5, 1);     // 1 token per second
        for (int i = 0; i < 5; i++) bucket.tryConsume(); // empty it
        assertFalse(bucket.tryConsume(), "bucket should be empty");

        Thread.sleep(1100);                              // wait ~1.1 seconds

        assertTrue(bucket.tryConsume(), "one token should have refilled");
        assertFalse(bucket.tryConsume(), "only one token, not two");
    }
}

