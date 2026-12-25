package tabstats.playerapi;

import org.junit.jupiter.api.Test;

import tabstats.playerapi.exception.ApiThrottleException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;

class PingCacheTest {
    private final AtomicLong now = new AtomicLong(1_000_000L);
    private final List<Runnable> queued = new ArrayList<>();
    private final AtomicInteger requests = new AtomicInteger();

    private PingCache cache(int answer) {
        return new PingCache(uuid -> {
            requests.incrementAndGet();
            return answer;
        }, queued::add, now::get);
    }

    private void runQueued() {
        List<Runnable> batch = new ArrayList<>(queued);
        queued.clear();
        for (Runnable task : batch) {
            task.run();
        }
    }

    @Test
    void theFirstAskStartsOneLookupAndLaterAsksAreAnswered() {
        PingCache cache = cache(87);
        UUID player = UUID.randomUUID();

        assertEquals(PingCache.UNKNOWN, cache.lookup(player));
        assertEquals(PingCache.UNKNOWN, cache.lookup(player));
        assertEquals(1, queued.size(), "a lookup already running is not started twice");

        runQueued();

        assertEquals(87, cache.lookup(player));
        assertEquals(1, requests.get());
    }

    @Test
    void onlyAFewLookupsRunAtOnce() {
        PingCache cache = cache(50);
        for (int i = 0; i < PingCache.MAX_IN_FLIGHT + 3; i++) {
            cache.lookup(UUID.randomUUID());
        }

        assertEquals(PingCache.MAX_IN_FLIGHT, queued.size());
    }

    @Test
    void aPlayerWithoutDataIsNotAskedAboutAgainForAWhile() {
        PingCache cache = cache(PingCache.UNKNOWN);
        UUID player = UUID.randomUUID();

        cache.lookup(player);
        runQueued();
        assertEquals(PingCache.UNKNOWN, cache.lookup(player));
        assertEquals(0, queued.size());

        now.addAndGet(PingCache.KEEP_MS);
        cache.lookup(player);
        assertEquals(1, queued.size(), "an old answer is looked up again");
    }

    @Test
    void anOldAnswerIsStillShownWhileItIsRefreshed() {
        PingCache cache = cache(120);
        UUID player = UUID.randomUUID();
        cache.lookup(player);
        runQueued();

        now.addAndGet(PingCache.KEEP_MS + 1);

        assertEquals(120, cache.lookup(player));
        assertEquals(1, queued.size());
    }

    @Test
    void aFailureCallsAPauseForEveryone() {
        PingCache cache = new PingCache(uuid -> {
            throw new Exception("HTTP 503");
        }, queued::add, now::get);

        cache.lookup(UUID.randomUUID());
        runQueued();

        cache.lookup(UUID.randomUUID());
        assertEquals(0, queued.size(), "nothing is asked during the pause");

        now.addAndGet(PingCache.PAUSE_AFTER_ERROR_MS);
        cache.lookup(UUID.randomUUID());
        assertEquals(1, queued.size());
    }

    @Test
    void aLongPauseIsNotCutShortByAnotherFailure() {
        List<Exception> failures = new ArrayList<>(Arrays.asList(new ApiThrottleException(false, 600_000L), new Exception("HTTP 500")));
        PingCache cache = new PingCache(uuid -> {
            throw failures.remove(0);
        }, queued::add, now::get);
        cache.lookup(UUID.randomUUID());
        cache.lookup(UUID.randomUUID());
        runQueued();

        now.addAndGet(599_999L);
        cache.lookup(UUID.randomUUID());
        assertEquals(0, queued.size());

        now.addAndGet(1L);
        cache.lookup(UUID.randomUUID());
        assertEquals(1, queued.size());
    }
}
