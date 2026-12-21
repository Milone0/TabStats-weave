package tabstats.playerapi.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.apache.http.Header;
import org.apache.http.HttpEntity;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.util.EntityUtils;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.ApiThrottleException;
import tabstats.playerapi.exception.BadJsonException;
import tabstats.playerapi.exception.NotCachedException;
import tabstats.playerapi.exception.PlayerNullException;
import tabstats.util.BuildInfo;
import tabstats.util.Log;

import com.google.common.util.concurrent.ThreadFactoryBuilder;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * Stats while Bordic is the stats source - the default, which needs no key - from the cache
 * bordic.xyz keeps of Hypixel's player data. It is a trimmed copy of the same player object, so the game classes read it like
 * a Hypixel answer - but it is up to about a day old, and it carries no winstreaks and only the
 * overall Duels stats.
 */
public class BordicStatsAPI {
    private static final String ENDPOINT = "https://api.bordic.xyz/v3/cache/hypixel?uuid=";
    /** The same cache for many players at once: POST {"uuids":[...]}, answered keyed by UUID. */
    private static final String BATCH_ENDPOINT = "https://api.bordic.xyz/v3/cache/hypixel";
    private static final int MAX_BATCH = 100;
    /** How long a first ask waits for others to join its batch - a lobby join asks for all within it. */
    private static final long BATCH_WINDOW_MS = 200L;
    /** How long an asker waits for its batch at most, the pauses before it included. */
    private static final long ANSWER_TIMEOUT_MS = 30_000L;
    private static final String USER_AGENT = "TabStats/" + BuildInfo.VERSION;
    /** Pause when bordic.xyz throttles without saying for how long. */
    private static final long DEFAULT_THROTTLE_MS = 30_000L;
    /**
     * Pause when bordic.xyz refuses outright (403). Its Cloudflare front blocks an address that
     * asked too much, and every request during the block only keeps it going.
     */
    private static final long BLOCKED_PAUSE_MS = 5L * 60L * 1000L;
    private static final ScheduledExecutorService FLUSHER = Executors.newSingleThreadScheduledExecutor(
            new ThreadFactoryBuilder().setNameFormat("TabStats-Bordic").setDaemon(true).build());
    private static final BordicBatcher BATCHER =
            new BordicBatcher(BordicStatsAPI::sendBatch, FLUSHER, BATCH_WINDOW_MS, MAX_BATCH);
    /**
     * How long batches are asked for one by one after bordic.xyz turned the batch request down.
     * Not for good: a single refusal may have been a hiccup, and one by one is slow.
     */
    static final long ONE_BY_ONE_MS = 10L * 60L * 1000L;
    /**
     * How long one batch may take when asked for one by one - well within {@link #ANSWER_TIMEOUT_MS},
     * so the askers get an answer rather than a timeout. Whoever is left over is asked again later.
     */
    static final long ONE_BY_ONE_BUDGET_MS = 20_000L;
    /** Until when every batch is asked for one by one, since bordic.xyz turned the batch request down. */
    private static volatile long oneByOneUntil;

    /**
     * Added to the answer {@link #getWholeObject} returns: when bordic.xyz last fetched the player
     * from Hypixel, in epoch milliseconds. Its presence is what marks stats as cached.
     */
    public static final String AS_OF = "tabstatsCachedAt";

    private static volatile long notBefore;

    /**
     * @return an object shaped like Hypixel's: a non-null "player" object, plus {@link #AS_OF}
     * @throws PlayerNullException when bordic.xyz has nothing on the player
     * @throws ApiThrottleException when bordic.xyz throttles, or asked for a pause a moment ago
     */
    public JsonObject getWholeObject(UUID uuid) throws PlayerNullException, ApiRequestException, BadJsonException {
        long wait = notBefore - System.currentTimeMillis();
        if (wait > 0L) {
            throw new ApiThrottleException(false, wait);
        }

        BordicBatcher.Outcome outcome;
        try {
            outcome = BATCHER.request(compact(uuid)).get(ANSWER_TIMEOUT_MS, TimeUnit.MILLISECONDS);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ApiRequestException("Interrupted while waiting for bordic.xyz");
        } catch (ExecutionException | TimeoutException ex) {
            throw new ApiRequestException("No answer from bordic.xyz: " + ex);
        }

        Exception error = outcome.error;
        if (error == null) {
            return outcome.whole;
        }
        if (error instanceof PlayerNullException) {
            throw (PlayerNullException) error;
        }
        if (error instanceof BadJsonException) {
            throw (BadJsonException) error;
        }
        if (error instanceof ApiRequestException) {
            throw (ApiRequestException) error;
        }
        throw new ApiRequestException(String.valueOf(error));
    }

    private static String compact(UUID uuid) {
        return uuid.toString().replace("-", "").toLowerCase(Locale.ROOT);
    }

    /** One batch, on the flusher thread: as one request, or one by one where that is not offered. */
    private static Map<String, BordicBatcher.Outcome> sendBatch(List<String> ids) {
        long wait = notBefore - System.currentTimeMillis();
        if (wait > 0L) {
            return allFailed(ids, new ApiThrottleException(false, wait));
        }

        if (asksOneByOne(System.currentTimeMillis())) {
            return sendOneByOne(ids);
        }

        JsonObject payload = new JsonObject();
        JsonArray uuids = new JsonArray();
        for (String id : ids) {
            uuids.add(new JsonPrimitive(id));
        }
        payload.add("uuids", uuids);

        HttpPost request = new HttpPost(BATCH_ENDPOINT);
        request.setHeader("Accept", "application/json");
        request.setHeader("User-Agent", USER_AGENT);
        request.setEntity(new StringEntity(payload.toString(), ContentType.APPLICATION_JSON));

        Response response;
        try {
            response = execute(request);
        } catch (IOException ex) {
            return allFailed(ids, new ApiRequestException("Could not reach bordic.xyz: " + ex));
        }

        ApiThrottleException pause = pauseFor(response);
        if (pause != null) {
            return allFailed(ids, pause);
        }

        if (response.status == 400 || response.status == 404 || response.status == 405) {
            turnedDownBatch(System.currentTimeMillis());
            Log.warn("bordic.xyz turned down a batch request (HTTP " + response.status + ") - asking for players one by one for the next "
                    + (ONE_BY_ONE_MS / 60_000L) + " minutes");
            return sendOneByOne(ids);
        }

        if (response.status < 200 || response.status >= 300) {
            return allFailed(ids, new ApiRequestException("bordic.xyz returned HTTP " + response.status));
        }

        return parseBatch(response.body, ids);
    }

    /** Whether batches go one by one at {@code now}, since bordic.xyz turned the batch request down a moment ago. */
    static boolean asksOneByOne(long now) {
        return now < oneByOneUntil;
    }

    /** bordic.xyz turned the batch request down at {@code now}: one by one for a while, then a batch again. */
    static void turnedDownBatch(long now) {
        oneByOneUntil = now + ONE_BY_ONE_MS;
    }

    private static Map<String, BordicBatcher.Outcome> sendOneByOne(List<String> ids) {
        return sendOneByOne(ids, BordicStatsAPI::fetchOne, System::currentTimeMillis);
    }

    /**
     * One request per player, one after the other - stopping as soon as bordic.xyz asks for a
     * pause, or once {@link #ONE_BY_ONE_BUDGET_MS} is used up. Whoever is left then fails, and is
     * asked for again with the next batch: a slow bordic.xyz otherwise kept the whole batch past
     * the askers' timeout, and they asked again for players that were still being fetched.
     */
    static Map<String, BordicBatcher.Outcome> sendOneByOne(List<String> ids, Function<String, BordicBatcher.Outcome> fetch,
                                                           LongSupplier clock) {
        Map<String, BordicBatcher.Outcome> results = new LinkedHashMap<>();
        long deadline = clock.getAsLong() + ONE_BY_ONE_BUDGET_MS;
        for (String id : ids) {
            long now = clock.getAsLong();
            long wait = notBefore - now;
            if (wait > 0L) {
                results.put(id, BordicBatcher.Outcome.failed(new ApiThrottleException(false, wait)));
                continue;
            }

            if (now >= deadline) {
                results.put(id, BordicBatcher.Outcome.failed(
                        new ApiRequestException("bordic.xyz is answering slowly - left for the next batch")));
                continue;
            }

            results.put(id, fetch.apply(id));
        }
        return results;
    }

    private static BordicBatcher.Outcome fetchOne(String id) {
        HttpGet request = new HttpGet(ENDPOINT + id);
        request.setHeader("Accept", "application/json");
        request.setHeader("User-Agent", USER_AGENT);

        Response response;
        try {
            response = execute(request);
        } catch (IOException ex) {
            return BordicBatcher.Outcome.failed(new ApiRequestException("Could not reach bordic.xyz: " + ex));
        }

        ApiThrottleException pause = pauseFor(response);
        if (pause != null) {
            return BordicBatcher.Outcome.failed(pause);
        }
        if (response.status == 404) {
            return BordicBatcher.Outcome.failed(new NotCachedException());
        }
        if (response.status < 200 || response.status >= 300) {
            return BordicBatcher.Outcome.failed(new ApiRequestException("bordic.xyz returned HTTP " + response.status));
        }

        try {
            return BordicBatcher.Outcome.ok(toWholeObject(response.body));
        } catch (PlayerNullException | BadJsonException ex) {
            return BordicBatcher.Outcome.failed(ex);
        }
    }

    private static final class Response {
        private final int status;
        private final long retryAfterMs;
        private final String body;

        private Response(int status, long retryAfterMs, String body) {
            this.status = status;
            this.retryAfterMs = retryAfterMs;
            this.body = body;
        }
    }

    private static Response execute(org.apache.http.client.methods.HttpUriRequest request) throws IOException {
        try (CloseableHttpResponse response = Http.CLIENT.execute(request)) {
            HttpEntity entity = response.getEntity();
            String body = entity == null ? "" : EntityUtils.toString(entity, StandardCharsets.UTF_8);
            return new Response(response.getStatusLine().getStatusCode(), retryAfterMs(response), body);
        }
    }

    /** The pause a 429 or 403 calls for, with the gate closed for everyone; null for any other answer. */
    private static ApiThrottleException pauseFor(Response response) {
        if (response.status == 429) {
            return pause(response.retryAfterMs > 0L ? response.retryAfterMs : DEFAULT_THROTTLE_MS, "throttled");
        }
        if (response.status == 403) {
            return refused();
        }
        return null;
    }

    /**
     * How long nothing should be asked of bordic.xyz, 0 when it may be asked now. The ping API sits
     * behind the same Cloudflare front, so it keeps to the same pauses.
     */
    static long millisUntilAllowed() {
        return Math.max(0L, notBefore - System.currentTimeMillis());
    }

    /** bordic.xyz refused a request outright (403): every lookup there pauses, stats and ping alike. */
    static ApiThrottleException refused() {
        return pause(BLOCKED_PAUSE_MS, "refused the request (HTTP 403, likely a Cloudflare block)");
    }

    /** Closes the gate for everyone, logging only when it was open. */
    private static ApiThrottleException pause(long millis, String reason) {
        if (System.currentTimeMillis() >= notBefore) {
            Log.warn("bordic.xyz " + reason + " - pausing stat lookups for " + (millis / 1000L) + "s");
        }
        notBefore = System.currentTimeMillis() + millis;
        return new ApiThrottleException(false, millis);
    }

    private static Map<String, BordicBatcher.Outcome> allFailed(List<String> ids, Exception error) {
        Map<String, BordicBatcher.Outcome> results = new LinkedHashMap<>();
        for (String id : ids) {
            results.put(id, BordicBatcher.Outcome.failed(error));
        }
        return results;
    }

    /**
     * Reads a batch answer: an object keyed by UUID, each value answered like a single lookup. A
     * wrapping {"players": {...}} and UUIDs with dashes or in capitals are taken as well. A player
     * the answer leaves out is not cached.
     */
    static Map<String, BordicBatcher.Outcome> parseBatch(String body, List<String> ids) {
        JsonObject root;
        try {
            JsonElement parsed = new JsonParser().parse(body);
            if (parsed == null || !parsed.isJsonObject()) {
                return allFailed(ids, new BadJsonException());
            }
            root = parsed.getAsJsonObject();
        } catch (RuntimeException ex) {
            return allFailed(ids, new BadJsonException());
        }

        JsonElement players = root.get("players");
        JsonObject byUuid = players != null && players.isJsonObject() ? players.getAsJsonObject() : root;

        Map<String, JsonElement> normalized = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : byUuid.entrySet()) {
            normalized.put(entry.getKey().replace("-", "").toLowerCase(Locale.ROOT), entry.getValue());
        }

        Map<String, BordicBatcher.Outcome> results = new LinkedHashMap<>();
        for (String id : ids) {
            JsonElement entry = normalized.get(id);
            if (entry == null || !entry.isJsonObject()) {
                results.put(id, BordicBatcher.Outcome.failed(new NotCachedException()));
                continue;
            }

            try {
                results.put(id, BordicBatcher.Outcome.ok(toWholeObject(entry.getAsJsonObject())));
            } catch (PlayerNullException ex) {
                results.put(id, BordicBatcher.Outcome.failed(ex));
            }
        }
        return results;
    }

    /**
     * Turns bordic.xyz's {@code {"success":true,"lastUpdated":..,"player":{..}}} into what the
     * game classes expect. Its JSON nulls are dropped, so a stat bordic.xyz leaves out reads as
     * missing - the way Hypixel itself leaves out a stat a player has none of. Current winstreaks
     * are dropped too: a cached one is from up to a day ago, and a winstreak that old says nothing
     * about the game at hand.
     */
    static JsonObject toWholeObject(String body) throws PlayerNullException, BadJsonException {
        JsonObject json;
        try {
            JsonElement parsed = new JsonParser().parse(body);
            if (parsed == null || !parsed.isJsonObject()) {
                throw new BadJsonException();
            }
            json = parsed.getAsJsonObject();
        } catch (RuntimeException ex) {
            throw new BadJsonException();
        }

        return toWholeObject(json);
    }

    /**
     * The same for an answer already parsed - one entry of a batch. Besides the usual
     * {@code {"success":..,"player":..}} this takes a bare player object, in case a batch answers
     * without the wrapping.
     */
    static JsonObject toWholeObject(JsonObject json) throws PlayerNullException {
        JsonObject playerObject;
        if (json.has("success") || json.has("player")) {
            JsonElement success = json.get("success");
            JsonElement player = json.get("player");
            if (success == null || !success.isJsonPrimitive() || !success.getAsBoolean()
                    || player == null || !player.isJsonObject()) {
                throw new NotCachedException();
            }
            playerObject = player.getAsJsonObject();
        } else if (json.has("stats") || json.has("displayname")) {
            playerObject = json;
        } else {
            throw new NotCachedException();
        }

        dropNulls(playerObject);
        dropCurrentWinstreaks(playerObject);

        JsonObject whole = new JsonObject();
        whole.addProperty("success", true);
        whole.add("player", playerObject);

        long asOf = 0L;
        JsonElement lastUpdated = json.get("lastUpdated");
        if (lastUpdated != null && lastUpdated.isJsonPrimitive()) {
            try {
                asOf = lastUpdated.getAsLong();
            } catch (NumberFormatException ignored) {
                // unknown age - treated as fetched just now, see below
            }
        }
        // Without a date the stats still came from the cache, so they are marked all the same
        whole.add(AS_OF, new JsonPrimitive(asOf > 0L ? asOf : System.currentTimeMillis()));
        return whole;
    }

    /**
     * Bedwars keeps the current streak as "winstreak" and "{mode}_winstreak", Duels as
     * "current_winstreak" and "current_{mode}_winstreak". Best winstreaks stay: they only grow.
     */
    private static void dropCurrentWinstreaks(JsonObject player) {
        JsonElement stats = player.get("stats");
        if (stats == null || !stats.isJsonObject()) {
            return;
        }

        JsonElement bedwars = stats.getAsJsonObject().get("Bedwars");
        if (bedwars != null && bedwars.isJsonObject()) {
            bedwars.getAsJsonObject().entrySet().removeIf(entry -> entry.getKey().endsWith("winstreak"));
        }

        JsonElement duels = stats.getAsJsonObject().get("Duels");
        if (duels != null && duels.isJsonObject()) {
            duels.getAsJsonObject().entrySet().removeIf(
                    entry -> entry.getKey().startsWith("current_") && entry.getKey().contains("winstreak"));
        }
    }

    private static void dropNulls(JsonElement element) {
        if (element == null) {
            return;
        }

        if (element.isJsonObject()) {
            Iterator<Map.Entry<String, JsonElement>> entries = element.getAsJsonObject().entrySet().iterator();
            while (entries.hasNext()) {
                JsonElement value = entries.next().getValue();
                if (value == null || value.isJsonNull()) {
                    entries.remove();
                } else {
                    dropNulls(value);
                }
            }
        } else if (element.isJsonArray()) {
            JsonArray array = element.getAsJsonArray();
            for (JsonElement value : array) {
                dropNulls(value);
            }
        }
    }

    private static long retryAfterMs(CloseableHttpResponse response) {
        Header header = response.getFirstHeader("Retry-After");
        if (header == null) {
            return -1L;
        }

        try {
            return Long.parseLong(header.getValue().trim()) * 1000L;
        } catch (NumberFormatException ex) {
            return -1L;
        }
    }
}
