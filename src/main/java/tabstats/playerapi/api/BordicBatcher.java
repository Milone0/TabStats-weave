package tabstats.playerapi.api;

import com.google.gson.JsonObject;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.NotCachedException;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Gathers single player lookups into batches. Joining a lobby asks for every player in it within a
 * moment, so whatever arrives within {@code windowMs} of the first ask goes out as one request -
 * or sooner, once {@code maxBatch} players are waiting.
 *
 * <p>Batches are sent on {@code flusher}, a thread of their own: the askers block on their answer,
 * and if they shared a pool with the sending, a full pool of askers would wait forever.
 */
final class BordicBatcher {
    /** What one player's lookup came to: the stats, or why there are none. */
    static final class Outcome {
        final JsonObject whole;
        final Exception error;

        private Outcome(JsonObject whole, Exception error) {
            this.whole = whole;
            this.error = error;
        }

        static Outcome ok(JsonObject whole) {
            return new Outcome(whole, null);
        }

        static Outcome failed(Exception error) {
            return new Outcome(null, error);
        }
    }

    /** Sends one batch. A player missing from the returned map counts as not cached. */
    interface Sender {
        Map<String, Outcome> send(List<String> ids);
    }

    private final Sender sender;
    private final ScheduledExecutorService flusher;
    private final long windowMs;
    private final int maxBatch;
    private final Map<String, CompletableFuture<Outcome>> pending = new LinkedHashMap<>();
    private boolean flushScheduled;

    BordicBatcher(Sender sender, ScheduledExecutorService flusher, long windowMs, int maxBatch) {
        this.sender = sender;
        this.flusher = flusher;
        this.windowMs = windowMs;
        this.maxBatch = maxBatch;
    }

    /** The answer for one player, once its batch is through. Asking twice joins the first ask. */
    CompletableFuture<Outcome> request(String id) {
        Map<String, CompletableFuture<Outcome>> full = null;
        CompletableFuture<Outcome> future;
        synchronized (this) {
            future = this.pending.get(id);
            if (future == null) {
                future = new CompletableFuture<>();
                this.pending.put(id, future);
            }

            if (this.pending.size() >= this.maxBatch) {
                full = drain();
            } else if (!this.flushScheduled) {
                this.flushScheduled = true;
                this.flusher.schedule(this::flush, this.windowMs, TimeUnit.MILLISECONDS);
            }
        }

        if (full != null) {
            Map<String, CompletableFuture<Outcome>> batch = full;
            this.flusher.execute(() -> send(batch));
        }
        return future;
    }

    private void flush() {
        Map<String, CompletableFuture<Outcome>> batch;
        synchronized (this) {
            this.flushScheduled = false;
            batch = drain();
        }
        send(batch);
    }

    private Map<String, CompletableFuture<Outcome>> drain() {
        Map<String, CompletableFuture<Outcome>> batch = new LinkedHashMap<>(this.pending);
        this.pending.clear();
        return batch;
    }

    private void send(Map<String, CompletableFuture<Outcome>> batch) {
        if (batch.isEmpty()) {
            return;
        }

        Map<String, Outcome> results;
        Outcome fallback = null;
        try {
            results = this.sender.send(new ArrayList<>(batch.keySet()));
        } catch (RuntimeException ex) {
            results = Collections.emptyMap();
            fallback = Outcome.failed(new ApiRequestException("bordic.xyz batch failed: " + ex));
        }

        for (Map.Entry<String, CompletableFuture<Outcome>> entry : batch.entrySet()) {
            Outcome outcome = results == null ? null : results.get(entry.getKey());
            if (outcome == null) {
                outcome = fallback != null ? fallback : Outcome.failed(new NotCachedException());
            }
            entry.getValue().complete(outcome);
        }
    }
}
