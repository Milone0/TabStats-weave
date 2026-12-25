package tabstats.playerapi;

import tabstats.playerapi.api.PingAPI;
import tabstats.playerapi.exception.ApiThrottleException;
import tabstats.util.Handler;
import tabstats.util.Log;

import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Executor;
import java.util.function.LongSupplier;

/**
 * The usual ping of the players in the tab, looked up at bordic.xyz on demand.
 *
 * <p>The tab asks every frame; only the first ask of a player starts a lookup, and only a few run at
 * once, so a full lobby is worked through over a few frames instead of in one burst. Answers are
 * kept for half an hour: the source only changes once a day. When the source fails, everything
 * waits a minute, or longer when it says so, rather than hammering it with every frame.
 */
public final class PingCache {
    /** What {@link #lookup} returns while nothing is known (yet). */
    public static final int UNKNOWN = PingAPI.NO_DATA;

    static final long KEEP_MS = 30L * 60L * 1000L;
    static final long PAUSE_AFTER_ERROR_MS = 60L * 1000L;
    static final int MAX_IN_FLIGHT = 4;
    private static final int MAX_ENTRIES = 2048;

    /** Looks one player up; returns {@link PingAPI#NO_DATA} when the source has nothing on them. */
    interface Fetcher {
        int fetch(String compactUuid) throws Exception;
    }

    private static final PingCache INSTANCE = new PingCache(
            new PingAPI()::fetchAveragePing, Handler::asExecutor, System::currentTimeMillis);

    private final Fetcher fetcher;
    private final Executor executor;
    private final LongSupplier clock;
    private final Map<UUID, Entry> entries = new ConcurrentHashMap<>();
    private final Set<UUID> inFlight = ConcurrentHashMap.newKeySet();
    private volatile long pausedUntil;

    PingCache(Fetcher fetcher, Executor executor, LongSupplier clock) {
        this.fetcher = fetcher;
        this.executor = executor;
        this.clock = clock;
    }

    public static PingCache get() {
        return INSTANCE;
    }

    /**
     * The player's usual ping in ms, or {@link #UNKNOWN}. Starts a lookup when the player is not
     * known or their answer has grown old; an old answer is still returned in the meantime.
     */
    public int lookup(UUID uuid) {
        if (uuid == null) {
            return UNKNOWN;
        }

        long now = this.clock.getAsLong();
        Entry entry = this.entries.get(uuid);
        if (entry != null && now < entry.expiresAt) {
            return entry.ping;
        }

        if (now >= this.pausedUntil && this.inFlight.size() < MAX_IN_FLIGHT && this.inFlight.add(uuid)) {
            if (this.entries.size() >= MAX_ENTRIES) {
                this.entries.clear();
            }

            startLookup(uuid);
        }

        return entry == null ? UNKNOWN : entry.ping;
    }

    private void startLookup(UUID uuid) {
        String compactUuid = uuid.toString().replace("-", "");
        try {
            this.executor.execute(() -> {
                try {
                    int ping = this.fetcher.fetch(compactUuid);
                    this.entries.put(uuid, new Entry(ping, this.clock.getAsLong() + KEEP_MS));
                } catch (ApiThrottleException ex) {
                    pause(Math.max(ex.getRetryAfterMs(), PAUSE_AFTER_ERROR_MS));
                } catch (Exception ex) {
                    boolean firstFailure = this.clock.getAsLong() >= this.pausedUntil;
                    pause(PAUSE_AFTER_ERROR_MS);
                    if (firstFailure) {
                        Log.warn("Ping lookup failed, pausing for a minute: " + ex.getMessage());
                    }
                } finally {
                    this.inFlight.remove(uuid);
                }
            });
        } catch (RuntimeException ex) {
            this.inFlight.remove(uuid);
            throw ex;
        }
    }

    /** A longer pause already running stays: another lookup sent before it must not cut it short. */
    private synchronized void pause(long millis) {
        this.pausedUntil = Math.max(this.pausedUntil, this.clock.getAsLong() + millis);
    }

    private static final class Entry {
        private final int ping;
        private final long expiresAt;

        private Entry(int ping, long expiresAt) {
            this.ping = ping;
            this.expiresAt = expiresAt;
        }
    }
}
