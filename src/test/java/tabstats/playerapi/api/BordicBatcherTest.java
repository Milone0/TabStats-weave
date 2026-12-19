package tabstats.playerapi.api;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.NotCachedException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BordicBatcherTest {
    private final ScheduledExecutorService flusher = Executors.newSingleThreadScheduledExecutor();
    private final List<List<String>> batches = new CopyOnWriteArrayList<>();

    @AfterEach
    void stop() {
        this.flusher.shutdownNow();
    }

    /** Answers every id it is sent with a player of that name. */
    private BordicBatcher batcher(long windowMs, int maxBatch) {
        return new BordicBatcher(ids -> {
            this.batches.add(new ArrayList<>(ids));
            Map<String, BordicBatcher.Outcome> answers = new HashMap<>();
            for (String id : ids) {
                JsonObject whole = new JsonObject();
                whole.addProperty("id", id);
                answers.put(id, BordicBatcher.Outcome.ok(whole));
            }
            return answers;
        }, this.flusher, windowMs, maxBatch);
    }

    private static BordicBatcher.Outcome await(CompletableFuture<BordicBatcher.Outcome> future) throws Exception {
        return future.get(5, TimeUnit.SECONDS);
    }

    @Test
    void asksWithinTheWindowGoOutAsOneRequest() throws Exception {
        BordicBatcher batcher = batcher(100, 100);

        CompletableFuture<BordicBatcher.Outcome> a = batcher.request("a");
        CompletableFuture<BordicBatcher.Outcome> b = batcher.request("b");
        CompletableFuture<BordicBatcher.Outcome> c = batcher.request("c");

        assertEquals("b", await(b).whole.get("id").getAsString());
        await(a);
        await(c);
        assertEquals(1, this.batches.size());
        assertEquals(Arrays.asList("a", "b", "c"), this.batches.get(0));
    }

    @Test
    void theSamePlayerTwiceIsAskedForOnce() throws Exception {
        BordicBatcher batcher = batcher(50, 100);

        CompletableFuture<BordicBatcher.Outcome> first = batcher.request("a");
        CompletableFuture<BordicBatcher.Outcome> second = batcher.request("a");

        assertSame(first, second);
        await(first);
        assertEquals(Arrays.asList("a"), this.batches.get(0));
    }

    @Test
    void aFullBatchGoesOutWithoutWaitingAndTheRestFollows() throws Exception {
        BordicBatcher batcher = batcher(60_000, 3);
        List<CompletableFuture<BordicBatcher.Outcome>> futures = new ArrayList<>();
        for (String id : Arrays.asList("a", "b", "c", "d", "e", "f")) {
            futures.add(batcher.request(id));
        }

        // Two full batches; with a one-minute window, nothing but the size could have sent them
        for (CompletableFuture<BordicBatcher.Outcome> future : futures) {
            await(future);
        }
        assertEquals(2, this.batches.size());
        assertEquals(Arrays.asList("a", "b", "c"), this.batches.get(0));
        assertEquals(Arrays.asList("d", "e", "f"), this.batches.get(1));
    }

    @Test
    void aPlayerTheAnswerLeavesOutIsNotCached() throws Exception {
        BordicBatcher batcher = new BordicBatcher(ids -> new HashMap<>(), this.flusher, 10, 100);

        assertTrue(await(batcher.request("a")).error instanceof NotCachedException);
    }

    @Test
    void aSenderThatBlowsUpFailsTheWholeBatch() throws Exception {
        BordicBatcher batcher = new BordicBatcher(ids -> {
            throw new IllegalStateException("boom");
        }, this.flusher, 10, 100);

        CompletableFuture<BordicBatcher.Outcome> a = batcher.request("a");
        CompletableFuture<BordicBatcher.Outcome> b = batcher.request("b");

        assertTrue(await(a).error instanceof ApiRequestException);
        assertTrue(await(b).error instanceof ApiRequestException);
    }
}
