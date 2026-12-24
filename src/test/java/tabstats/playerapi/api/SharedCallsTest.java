package tabstats.playerapi.api;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SharedCallsTest {
    private final SharedCalls<String, Integer> calls = new SharedCalls<>();
    private final AtomicInteger made = new AtomicInteger();

    @Test
    void twoAtTheSameMomentShareOneCall() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch answer = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try {
            Future<Integer> first = pool.submit(() -> this.calls.get("hans", () -> {
                started.countDown();
                answer.await();
                return this.made.incrementAndGet();
            }));
            assertTrue(started.await(10, TimeUnit.SECONDS));
            Future<Integer> second = pool.submit(() -> this.calls.get("hans", this.made::incrementAndGet));
            Thread.sleep(100L);
            assertFalse(second.isDone(), "waits for the first");

            answer.countDown();
            assertEquals(1, first.get(10, TimeUnit.SECONDS));
            assertEquals(1, second.get(10, TimeUnit.SECONDS));
        } finally {
            pool.shutdownNow();
        }
    }

    @Test
    void aLaterOneIsMadeAnewAlsoAfterAFailure() throws Exception {
        assertThrows(ExecutionException.class, () -> this.calls.get("hans", () -> {
            throw new IOException();
        }));
        assertEquals(1, this.calls.get("hans", this.made::incrementAndGet));
        assertEquals(2, this.calls.get("hans", this.made::incrementAndGet));
    }
}
