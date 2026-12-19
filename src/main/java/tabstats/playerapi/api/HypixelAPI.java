package tabstats.playerapi.api;

import tabstats.config.ModConfig;
import tabstats.config.StatsSource;
import tabstats.util.Handler;
import tabstats.playerapi.exception.*;
import tabstats.util.Log;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.apache.http.Header;
import org.apache.http.HttpEntity;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;

import java.io.IOException;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Locale;
import java.util.UUID;

public class HypixelAPI {
    private static final String PLAYER_ENDPOINT = "https://api.hypixel.net/v2/player?uuid=%s";
    /** Pause when Hypixel throttles without saying for how long. */
    private static final long DEFAULT_KEY_THROTTLE_MS = 10_000L;
    private static final long DEFAULT_GLOBAL_THROTTLE_MS = 30_000L;
    /** Hypixel refuses the same player again for about a minute. */
    public static final long PLAYER_COOLDOWN_MS = 60_000L;

    /**
     * No request goes out before this moment. One throttle answer closes the gate for every
     * caller at once - retrying each player on its own clock would keep the throttle alive.
     */
    private static volatile long notBefore;
    private static volatile String lastRejectedKey;

    /** What Hypixel made of a key, see {@link #checkKey}. */
    public enum KeyCheck {
        VALID,
        INVALID,
        /** No answer that says either way: offline, Hypixel down, or something unexpected. */
        UNREACHABLE
    }

    /** Asked for when a key is checked. Any player does; this one has been around forever. */
    private static final String PROBE_UUID = "069a79f444e94726a5befca90e38aaf5";

    /**
     * Asks Hypixel whether it takes a key, with one player request - the same kind the mod makes
     * all the time. Blocks; run it off the client thread.
     */
    public static KeyCheck checkKey(String apiKey) {
        String key = apiKey == null ? "" : apiKey.trim();
        if (key.isEmpty()) {
            return KeyCheck.INVALID;
        }

        HttpGet request = new HttpGet(String.format(PLAYER_ENDPOINT, PROBE_UUID));
        request.addHeader("Accept", "application/json");
        request.addHeader("API-Key", key);
        try (CloseableHttpResponse response = Http.CLIENT.execute(request)) {
            EntityUtils.consumeQuietly(response.getEntity());
            int status = response.getStatusLine().getStatusCode();
            if (status == 200 || status == 429) {
                // A throttled key is a key Hypixel knows
                lastRejectedKey = null;
                return KeyCheck.VALID;
            }
            return status == 403 ? KeyCheck.INVALID : KeyCheck.UNREACHABLE;
        } catch (IOException ex) {
            return KeyCheck.UNREACHABLE;
        }
    }

    /** How long requests are paused for, 0 when they may go out right away. */
    public static long millisUntilAllowed() {
        return Math.max(0L, notBefore - System.currentTimeMillis());
    }

    /**
     * Unless Hypixel is the chosen stats source, the answer comes from the bordic.xyz cache instead
     * ({@link BordicStatsAPI}): older, and without winstreaks, but stats all the same. Such an
     * answer carries {@link BordicStatsAPI#AS_OF}. A key Hypixel rejects switches the source back
     * to Bordic, so an expired key leaves older stats behind rather than an empty tab.
     *
     * @param uuid Target player's UUID
     * @return JsonObject of the player's whole api result, with a non-null "player" object
     * @throws InvalidKeyException never at the moment: a missing or rejected key falls back to the cache
     * @throws PlayerNullException If Target Player UUID is returned Null from the Hypixel API
     * @throws ApiThrottleException If requests are paused, or Hypixel throttled this one
     * @throws PlayerCooldownException If Hypixel refused this player because they were asked for a moment ago
     * @throws ApiRequestException If the request failed in any other way, network errors included
     * @throws BadJsonException If the answer was not a JSON object
     */
    public JsonObject getWholeObject(UUID uuid) throws InvalidKeyException, PlayerNullException, ApiRequestException, BadJsonException {
        ModConfig config = ModConfig.getInstance();
        String apiKey = config.getApiKey().trim();
        if (config.getStatsSource() != StatsSource.HYPIXEL || apiKey.isEmpty()) {
            return new BordicStatsAPI().getWholeObject(uuid);
        }

        long wait = millisUntilAllowed();
        if (wait > 0L) {
            throw new ApiThrottleException(false, wait);
        }

        HttpGet request = new HttpGet(String.format(PLAYER_ENDPOINT, uuid.toString().replace("-", "")));
        request.addHeader("Accept", "application/json");
        // A header rather than a query parameter, so the key never ends up in a logged URL
        request.addHeader("API-Key", apiKey);

        int status;
        long remaining;
        long resetMs;
        JsonObject obj;
        try (CloseableHttpResponse response = Http.CLIENT.execute(request)) {
            status = response.getStatusLine().getStatusCode();
            remaining = headerSeconds(response, "RateLimit-Remaining");
            resetMs = headerSeconds(response, "RateLimit-Reset") * 1000L;

            HttpEntity entity = response.getEntity();
            if (entity == null) {
                throw new ApiRequestException("Hypixel API returned no body (HTTP " + status + ")");
            }

            try (InputStreamReader reader = new InputStreamReader(entity.getContent(), StandardCharsets.UTF_8)) {
                JsonElement parsed = new JsonParser().parse(reader);
                if (parsed == null || !parsed.isJsonObject()) {
                    throw new BadJsonException();
                }
                obj = parsed.getAsJsonObject();
            } catch (JsonParseException ex) {
                throw new BadJsonException();
            } finally {
                EntityUtils.consumeQuietly(entity);
            }
        } catch (IOException ex) {
            throw new ApiRequestException("Could not reach the Hypixel API: " + ex);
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
            closeGate(resetMs, "request window used up");
        }

        if (!success) {
            if (throttled) {
                long pause = resetMs > 0L ? resetMs : (global ? DEFAULT_GLOBAL_THROTTLE_MS : DEFAULT_KEY_THROTTLE_MS);
                closeGate(pause, cause.isEmpty() ? "HTTP " + status : cause);
                throw new ApiThrottleException(global, pause);
            }

            if (status == 403 || "Invalid API key".equalsIgnoreCase(cause)) {
                if (!apiKey.equals(lastRejectedKey)) {
                    lastRejectedKey = apiKey;
                    Log.warn("Hypixel rejected the API key - switching the stats source to Bordic; set a new key under /tabstats -> Stats Source");
                    // Developer keys expire after a few days; older stats beat an empty tab
                    Handler.onClientThread(() -> {
                        ModConfig.getInstance().setStatsSource(StatsSource.BORDIC);
                        ModConfig.getInstance().save();
                    });
                }
                return new BordicStatsAPI().getWholeObject(uuid);
            }

            throw cause.isEmpty() ? new ApiRequestException("Hypixel API request failed (HTTP " + status + ")") : new ApiRequestException(cause);
        }

        JsonElement playerElement = obj.get("player");
        if (playerElement == null || !playerElement.isJsonObject()) {
            throw new PlayerNullException();
        }

        return obj;
    }

    private static void closeGate(long millis, String reason) {
        long until = System.currentTimeMillis() + millis;
        if (until > notBefore) {
            if (millisUntilAllowed() == 0L) {
                Log.info("Hypixel API throttled (" + reason + ") - pausing requests for " + (millis / 1000L) + "s");
            }
            notBefore = until;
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

    /** A numeric response header, or -1 when it is missing or not a number. */
    private static long headerSeconds(CloseableHttpResponse response, String name) {
        Header header = response.getFirstHeader(name);
        if (header == null) {
            return -1L;
        }

        try {
            return Long.parseLong(header.getValue().trim());
        } catch (NumberFormatException ex) {
            return -1L;
        }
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
