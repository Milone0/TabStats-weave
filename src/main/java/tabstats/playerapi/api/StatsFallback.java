package tabstats.playerapi.api;

import com.google.gson.JsonObject;
import tabstats.config.StatsSource;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.ApiThrottleException;
import tabstats.playerapi.exception.BadJsonException;
import tabstats.playerapi.exception.KeyRejectedException;
import tabstats.playerapi.exception.NotCachedException;
import tabstats.playerapi.exception.PlayerCooldownException;
import tabstats.playerapi.exception.PlayerNullException;
import tabstats.playerapi.exception.UnreachableException;
import tabstats.util.Log;
import tabstats.recorder.Recorder;

import java.util.EnumMap;
import java.util.Map;
import java.util.UUID;
import java.util.function.LongSupplier;

/**
 * Asks the chosen stats source, and the other one when that fails. The choice itself stays: every
 * lookup begins with the chosen source again, except for a moment after it could not be reached.
 * As a second choice, a source that could not be reached a moment ago is not asked at all.
 */
final class StatsFallback {
    /** Asks one source about a player. Blocks. */
    interface Fetcher {
        JsonObject fetch(StatsSource source, UUID uuid) throws PlayerNullException, ApiRequestException, BadJsonException;
    }

    /**
     * How long the other source goes first after one could not be reached: every request would
     * otherwise run into the timeout before it is answered elsewhere. A throttle needs none of
     * this, as a paused source turns requests down at once.
     */
    static final long DETOUR_MS = 30_000L;

    private final LongSupplier clock;
    private final Map<StatsSource, Pause> unreachable = new EnumMap<>(StatsSource.class);

    StatsFallback(LongSupplier clock) {
        this.clock = clock;
        for (StatsSource source : StatsSource.values()) {
            this.unreachable.put(source, new Pause());
        }
    }

    /** @throws PlayerNullException also when only the chosen source's cache does not have the player */
    JsonObject fetch(UUID uuid, StatsSource chosen, Fetcher fetcher)
            throws PlayerNullException, ApiRequestException, BadJsonException {
        StatsSource other = chosen == StatsSource.BORDIC ? StatsSource.HYPIXEL : StatsSource.BORDIC;
        boolean detour = isUnreachable(chosen) && !isUnreachable(other);
        StatsSource first = detour ? other : chosen;
        StatsSource second = detour ? chosen : other;
        Recorder.changed("detour", "", detour ? first + " first" : null);

        Exception firstError;
        try {
            return fetcher.fetch(first, uuid);
        } catch (PlayerNullException | ApiRequestException | BadJsonException ex) {
            firstError = failed(first, chosen, ex);
        }

        Exception secondError;
        long left = unreachableFor(second);
        if (left > 0L) {
            // Another timeout for every player would only hold up everyone
            secondError = new ApiThrottleException(false, left);
        } else {
            try {
                return fetcher.fetch(second, uuid);
            } catch (PlayerNullException | ApiRequestException | BadJsonException ex) {
                secondError = failed(second, chosen, ex);
            }
        }

        throw rethrow(detour ? reported(secondError, firstError) : reported(firstError, secondError));
    }

    /** Whether a source could not be reached a moment ago. */
    boolean isUnreachable(StatsSource source) {
        return unreachableFor(source) > 0L;
    }

    private long unreachableFor(StatsSource source) {
        return this.unreachable.get(source).left(this.clock.getAsLong());
    }

    /** Hands the failure back when the other source is worth asking, and throws it when it settles the matter. */
    private Exception failed(StatsSource source, StatsSource chosen, Exception ex)
            throws PlayerNullException, ApiRequestException, BadJsonException {
        Recorder.write("source", "name", source, "chosen", chosen, "final", isFinal(ex, source == chosen), "error", ex);
        if (isFinal(ex, source == chosen)) {
            throw rethrow(ex);
        }

        if (ex instanceof UnreachableException
                && this.unreachable.get(source).start(DETOUR_MS, this.clock.getAsLong())) {
            Log.warn(source.getDisplayName() + " cannot be reached - the other stats source goes first for "
                    + (DETOUR_MS / 1000L) + "s: " + ex.getMessage());
        }
        return ex;
    }

    /**
     * Whether a failure is an answer rather than an outage. That Hypixel has no such player holds
     * everywhere. That the cache does not have one counts only while the cache is the chosen source,
     * and there it does not use up the key's requests either. A player Hypixel just handed out is
     * known already, or will be in a minute.
     */
    private static boolean isFinal(Exception ex, boolean fromChosen) {
        if (ex instanceof NotCachedException || ex instanceof PlayerCooldownException) {
            return fromChosen;
        }
        return ex instanceof PlayerNullException;
    }

    /** What to report when both failed: the chosen source's error, or the shorter of two waits. */
    private static Exception reported(Exception ofChosen, Exception ofOther) {
        if (ofChosen instanceof KeyRejectedException) {
            return ofOther;
        }

        long wait = waitOf(ofChosen);
        long otherWait = waitOf(ofOther);
        return wait >= 0L && otherWait >= 0L && otherWait < wait ? new ApiThrottleException(false, otherWait) : ofChosen;
    }

    /** How long a failure asks to wait, -1 when it does not say. */
    private static long waitOf(Exception ex) {
        if (ex instanceof ApiThrottleException) {
            return ((ApiThrottleException) ex).getRetryAfterMs();
        }
        return ex instanceof PlayerCooldownException ? ((PlayerCooldownException) ex).getRetryAfterMs() : -1L;
    }

    /** Throws the exception as what it is; the return type only lets callers write {@code throw}. */
    private static RuntimeException rethrow(Exception ex)
            throws PlayerNullException, ApiRequestException, BadJsonException {
        if (ex instanceof PlayerNullException) {
            throw (PlayerNullException) ex;
        }
        if (ex instanceof BadJsonException) {
            throw (BadJsonException) ex;
        }
        throw (ApiRequestException) ex;
    }
}
