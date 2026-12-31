package tabstats.playerapi.api;

import tabstats.config.ModConfig;
import tabstats.config.StatsSource;
import tabstats.util.Handler;
import tabstats.playerapi.exception.*;
import tabstats.util.Log;
import com.google.common.base.Throwables;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.apache.http.client.methods.HttpGet;

import java.io.IOException;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Semaphore;

public class HypixelAPI {
    private static final String PLAYER_ENDPOINT = "https://api.hypixel.net/v2/player?uuid=%s";
    /** Pause when Hypixel throttles without saying for how long. */
    private static final long DEFAULT_KEY_THROTTLE_MS = 10_000L;
    private static final long DEFAULT_GLOBAL_THROTTLE_MS = 30_000L;
    /** Hypixel refuses the same player again for about a minute. */
    public static final long PLAYER_COOLDOWN_MS = 60_000L;

    /**
     * While this runs, no request goes out. One throttle answer closes the gate for every caller at
     * once - retrying each player on its own clock would keep the throttle alive. This one is about Hypixel as a whole; a throttle of one key is in {@link #KEY_PAUSES}.
     */
    private static final Pause PAUSE = new Pause();
    /** The keys that are throttled. Another key has a request window of its own. */
    private static final Map<String, Pause> KEY_PAUSES = new ConcurrentHashMap<>();
    /** The key Hypixel rejected last, which is not worth falling back on. */
    private static volatile String lastRejectedKey;
    private static final StatsFallback FALLBACK = new StatsFallback(System::currentTimeMillis);
    /**
     * How many requests go to Hypixel at once. The loads of a whole lobby run on threads of their
     * own ({@link Handler#scheduleWaiting}), and would ask for everyone in the same moment.
     */
    private static final Semaphore SLOTS = new Semaphore(16, true);
    /** Until when Hypixel refuses a player it just handed out, or just refused. */
    private static final Map<UUID, Long> COOLDOWNS = new ConcurrentHashMap<>();
    /** The requests under way, by key and player. */
    private static final SharedCalls<String, JsonObject> CALLS = new SharedCalls<>();

    /**
     * Asks Hypixel whether it takes a key, with one player request - the same kind the mod makes
     * all the time. Blocks; run it off the client thread.
     */
    public static KeyCheck checkKey(String apiKey) {
        String key = apiKey == null ? "" : apiKey.trim();
        if (key.isEmpty()) {
            return KeyCheck.INVALID;
        }

        HttpGet request = new HttpGet(String.format(PLAYER_ENDPOINT, KeyCheck.PROBE_UUID));
        request.addHeader("Accept", "application/json");
        request.addHeader(Http.API_KEY, key);
        try {
            KeyCheck result = keyCheckOf(Http.execute(request));
            if (result == KeyCheck.VALID) {
                lastRejectedKey = null;
            } else if (result == KeyCheck.INVALID) {
                lastRejectedKey = key;
            }
            return result;
        } catch (IOException ex) {
            return KeyCheck.UNREACHABLE;
        }
    }

    /** What the answer to the probe request says about the key. */
    static KeyCheck keyCheckOf(Http.Response response) {
        if (!isHypixels(response.json())) {
            return KeyCheck.UNREACHABLE;
        }
        if (response.status == 200 || response.status == 429) {
            // A throttled key is a key Hypixel knows
            return KeyCheck.VALID;
        }
        return response.status == 403 ? KeyCheck.INVALID : KeyCheck.UNREACHABLE;
    }

    /** Lifts any pause, so one test does not leave the next waiting. */
    static void openGate() {
        PAUSE.lift();
        KEY_PAUSES.clear();
    }

    /** How long requests with a key are paused for, 0 when they may go out right away. */
    static long millisUntilAllowed(String apiKey) {
        return millisUntilAllowed(apiKey, System.currentTimeMillis());
    }

    /** @param apiKey null for what holds for every key */
    private static long millisUntilAllowed(String apiKey, long now) {
        Pause ofKey = apiKey == null ? null : KEY_PAUSES.get(apiKey);
        return Math.max(PAUSE.left(now), ofKey == null ? 0L : ofKey.left(now));
    }

    /**
     * How long Hypixel would still refuse a player because they were asked for a moment ago; 0 when
     * they can be asked for, which with Bordic as the source is always.
     */
    public static long playerCooldownLeft(UUID uuid) {
        return ModConfig.getInstance().getStatsSource() == StatsSource.HYPIXEL
                ? cooldownLeft(uuid, System.currentTimeMillis()) : 0L;
    }

    static long cooldownLeft(UUID uuid, long now) {
        Long until = COOLDOWNS.get(uuid);
        return until == null ? 0L : Math.max(0L, until - now);
    }

    static void startCooldown(UUID uuid, long now) {
        COOLDOWNS.values().removeIf(until -> until <= now);
        COOLDOWNS.put(uuid, now + PLAYER_COOLDOWN_MS);
    }

    /**
     * Asks the chosen stats source, and the other one while that fails, see {@link StatsFallback}.
     * An answer from the bordic.xyz cache ({@link BordicStatsAPI}) is older and without winstreaks,
     * and carries {@link BordicStatsAPI#AS_OF}. Hypixel only comes into it with a key it has not
     * rejected. A rejected one also switches the source to Bordic for good.
     *
     * @param uuid Target player's UUID
     * @return JsonObject of the player's whole api result, with a non-null "player" object
     * @throws PlayerNullException If Target Player UUID is returned Null from the Hypixel API
     * @throws ApiThrottleException If requests are paused, or Hypixel throttled this one
     * @throws PlayerCooldownException If this player was asked for a moment ago, so Hypixel refused them or would
     * @throws ApiRequestException If the request failed in any other way, network errors included
     * @throws BadJsonException If the answer was not a JSON object
     */
    public JsonObject getWholeObject(UUID uuid) throws PlayerNullException, ApiRequestException, BadJsonException {
        ModConfig config = ModConfig.getInstance();
        String apiKey = config.getApiKey().trim();
        StatsSource chosen = config.getStatsSource();
        // Bordic turns version 2 UUIDs down without asking, so they are not worth a request of the key either
        if (apiKey.isEmpty() || (chosen == StatsSource.BORDIC && (uuid.version() == 2 || apiKey.equals(lastRejectedKey)))) {
            return new BordicStatsAPI().getWholeObject(uuid);
        }

        return FALLBACK.fetch(uuid, chosen, (source, player) -> source == StatsSource.HYPIXEL
                ? askWithKey(apiKey, chosen, player) : new BordicStatsAPI().getWholeObject(player));
    }

    /** @throws KeyRejectedException when Hypixel does not take the key */
    private static JsonObject askWithKey(String apiKey, StatsSource chosen, UUID uuid)
            throws PlayerNullException, ApiRequestException, BadJsonException {
        boolean wasUnreachable = FALLBACK.isUnreachable(StatsSource.HYPIXEL);
        SLOTS.acquireUninterruptibly();
        JsonObject whole;
        try {
            if (!wasUnreachable && FALLBACK.isUnreachable(StatsSource.HYPIXEL)) {
                throw new UnreachableException("Hypixel stopped answering while this lookup waited its turn");
            }
            // Whoever waited for a slot meanwhile need not find out about the key again
            whole = chosen == StatsSource.BORDIC && apiKey.equals(lastRejectedKey) ? null : askOnce(apiKey, uuid);
        } finally {
            SLOTS.release();
        }
        if (whole != null) {
            if (apiKey.equals(lastRejectedKey)) {
                lastRejectedKey = null;
            }
            return whole;
        }

        lastRejectedKey = apiKey;
        Handler.onClientThread(() -> dropRejectedKey(apiKey));
        throw new KeyRejectedException();
    }

    /**
     * {@link #ask}, but the tab and a chat command wanting the same player at the same moment share
     * one request: Hypixel would refuse the second.
     */
    private static JsonObject askOnce(String apiKey, UUID uuid) throws PlayerNullException, ApiRequestException, BadJsonException {
        try {
            return CALLS.get(apiKey + ' ' + uuid, () -> ask(apiKey, uuid));
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiRequestException("Interrupted while waiting for the Hypixel API");
        } catch (ExecutionException ex) {
            Throwable cause = ex.getCause();
            Throwables.propagateIfInstanceOf(cause, PlayerNullException.class);
            Throwables.propagateIfInstanceOf(cause, ApiRequestException.class);
            Throwables.propagateIfInstanceOf(cause, BadJsonException.class);
            throw Throwables.propagate(cause);
        }
    }

    /** One request for a player; null when Hypixel rejected the key. */
    private static JsonObject ask(String apiKey, UUID uuid) throws PlayerNullException, ApiRequestException, BadJsonException {
        // Asking anyway would only use up a request
        long cooldown = cooldownLeft(uuid, System.currentTimeMillis());
        if (cooldown > 0L) {
            throw new PlayerCooldownException(cooldown);
        }

        long wait = millisUntilAllowed(apiKey);
        if (wait > 0L) {
            throw new ApiThrottleException(false, wait);
        }

        HttpGet request = new HttpGet(String.format(PLAYER_ENDPOINT, uuid.toString().replace("-", "")));
        request.addHeader("Accept", "application/json");
        // A header rather than a query parameter, so the key never ends up in a logged URL
        request.addHeader(Http.API_KEY, apiKey);

        Http.Response response;
        try {
            response = Http.execute(request);
        } catch (IOException ex) {
            throw new UnreachableException("Could not reach the Hypixel API: " + ex);
        }

        try {
            JsonObject whole = interpret(apiKey, response.status, response.headerNumber("RateLimit-Remaining"),
                    response.headerSecondsAsMs("RateLimit-Reset"), response.headerSecondsAsMs("Retry-After"), response.json());
            if (whole != null) {
                startCooldown(uuid, System.currentTimeMillis());
            }
            return whole;
        } catch (PlayerCooldownException ex) {
            startCooldown(uuid, System.currentTimeMillis());
            throw ex;
        }
    }

    /**
     * Switches to Bordic after Hypixel rejected a key: developer keys expire after a few days, and
     * older stats beat an empty tab. Not when another key was set since the request went out - the
     * rejection is about the old one - nor when Bordic is the source already. Client thread.
     */
    static void dropRejectedKey(String rejected) {
        ModConfig config = ModConfig.getInstance();
        if (!rejected.equals(config.getApiKey().trim()) || config.getStatsSource() != StatsSource.HYPIXEL) {
            return;
        }

        Log.warn("Hypixel rejected the API key - switching the stats source to Bordic; set a new key under /tabstats -> Stats Source");
        config.setStatsSource(StatsSource.BORDIC);
        config.save();
    }

    /**
     * What an answer of Hypixel's comes to, the status checked before the body is trusted.
     *
     * @param apiKey       the key the request was sent with
     * @param remaining    the RateLimit-Remaining header, -1 when there is none
     * @param resetMs      the RateLimit-Reset header in milliseconds, -1 when there is none
     * @param retryAfterMs the Retry-After header in milliseconds, -1 when there is none
     * @param obj          the body, or null when it was missing or no JSON object
     * @return the whole answer, with a non-null "player" object; null when the key was rejected
     */
    static JsonObject interpret(String apiKey, int status, long remaining, long resetMs, long retryAfterMs, JsonObject obj)
            throws PlayerNullException, ApiRequestException, BadJsonException {
        // An error page's throttle may be about the address rather than the key
        boolean errorPage = !isHypixels(obj);
        if (errorPage) {
            /*
             * An error page of whatever sits in front of the API, not an answer of Hypixel's
             * own. A 429 is a throttle all the same, and a 5xx means the API is down or
             * overloaded - either way every request pauses, instead of each player asking again
             * within a second and keeping it that way.
             */
            if (status == 429) {
                obj = new JsonObject();
            } else if (status >= 500) {
                long pause = retryAfterMs > 0L ? retryAfterMs : DEFAULT_KEY_THROTTLE_MS;
                closeGate(null, pause, "HTTP " + status);
                throw new ApiThrottleException(false, pause);
            } else {
                // A 403 included: from a proxy it says nothing about the key, so the source stays
                throw new BadJsonException("Hypixel API gave no answer of its own (HTTP " + status + ")");
            }
        }

        boolean success = isTrue(obj, "success");
        boolean global = isTrue(obj, "global");
        boolean throttled = !success && (global || isTrue(obj, "throttle") || status == 429);
        String cause = asString(obj, "cause");

        /*
         * Hypixel also answers 429 when the same player was asked for within the last minute,
         * e.g. by /bw right before the tab list wanted them. That says nothing about the key, so
         * only this player waits - closing the gate over it once paused every request for the
         * rest of the five-minute window, and a pre-game lobby went by without any stats.
         */
        if (throttled && !global && isPlayerCooldown(cause, remaining)) {
            throw new PlayerCooldownException(PLAYER_COOLDOWN_MS);
        }

        if (remaining == 0L && resetMs > 0L) {
            // The window is used up; asking again before it resets only earns a throttle
            closeGate(apiKey, resetMs, "request window used up");
        }

        if (!success) {
            if (throttled) {
                long pause = resetMs > 0L ? resetMs
                        : retryAfterMs > 0L ? retryAfterMs
                        : (global ? DEFAULT_GLOBAL_THROTTLE_MS : DEFAULT_KEY_THROTTLE_MS);
                closeGate(global || errorPage ? null : apiKey, pause, cause.isEmpty() ? "HTTP " + status : cause);
                throw new ApiThrottleException(global, pause);
            }

            if (status == 403 || "Invalid API key".equalsIgnoreCase(cause)) {
                return null;
            }

            throw cause.isEmpty() ? new ApiRequestException("Hypixel API request failed (HTTP " + status + ")") : new ApiRequestException(cause);
        }

        JsonElement playerElement = obj.get("player");
        if (playerElement == null || !playerElement.isJsonObject()) {
            throw new PlayerNullException();
        }

        return obj;
    }

    /**
     * Whether Hypixel itself answered: it always says whether there was success. Cloudflare in front
     * of it reports its own errors as JSON too, and those say nothing about the key.
     */
    private static boolean isHypixels(JsonObject obj) {
        JsonElement success = obj == null ? null : obj.get("success");
        return success != null && success.isJsonPrimitive() && success.getAsJsonPrimitive().isBoolean();
    }

    /** @param apiKey the key to pause, or null for every one */
    private static synchronized void closeGate(String apiKey, long millis, String reason) {
        long now = System.currentTimeMillis();
        if (millisUntilAllowed(apiKey, now) == 0L) {
            Log.info("Hypixel API throttled (" + reason + ") - pausing requests for " + (millis / 1000L) + "s");
        }
        if (apiKey == null) {
            PAUSE.start(millis, now);
        } else {
            KEY_PAUSES.values().removeIf(pause -> pause.left(now) == 0L);
            KEY_PAUSES.computeIfAbsent(apiKey, key -> new Pause()).start(millis, now);
        }
    }

    /**
     * Whether a throttle answer is about the one player asked for rather than the key. Hypixel
     * says so in the cause; failing that, a key with requests left in its window cannot be the
     * one that ran out.
     */
    private static boolean isPlayerCooldown(String cause, long remaining) {
        return cause.toLowerCase(Locale.ROOT).contains("too recently") || remaining > 0L;
    }

    private static boolean isTrue(JsonObject obj, String key) {
        JsonElement element = obj.get(key);
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isBoolean() && element.getAsBoolean();
    }

    private static String asString(JsonObject obj, String key) {
        JsonElement element = obj.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
    }
}
