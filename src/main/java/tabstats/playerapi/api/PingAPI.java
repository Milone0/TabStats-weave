package tabstats.playerapi.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.apache.http.client.methods.HttpGet;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.ApiThrottleException;
import tabstats.util.BuildInfo;
import tabstats.util.Log;

import java.io.IOException;

/**
 * A player's usual ping, from bordic.xyz. Hypixel tells every client in a game that everyone has a
 * ping of 1, so the real one cannot be read in-game; bordic.xyz records pings where they are still
 * visible and serves one entry per day with the minimum, average and maximum. No key is needed.
 */
public class PingAPI {
    private static final String ENDPOINT = "https://bordic.xyz/api/v2/resources/ping?uuid=";
    private static final String USER_AGENT = "TabStats/" + BuildInfo.VERSION;

    /** What a lookup found: the average of the most recent day, or that nothing is recorded. */
    public static final int NO_DATA = -1;

    /**
     * @param compactUuid the player's UUID without dashes
     * @return the average ping of the most recent recorded day, or {@link #NO_DATA}
     */
    public int fetchAveragePing(String compactUuid) throws ApiRequestException {
        long wait = BordicStatsAPI.millisUntilAllowed();
        if (wait > 0L) {
            throw new ApiThrottleException(false, wait);
        }

        HttpGet request = new HttpGet(ENDPOINT + compactUuid);
        request.setHeader("Accept", "application/json");
        request.setHeader("User-Agent", USER_AGENT);

        try {
            Http.Response response = Http.execute(request);

            // A player bordic.xyz has never seen is a 404, not an error
            if (response.status == 404) {
                return NO_DATA;
            }

            if (response.status == 403) {
                throw BordicStatsAPI.refused();
            }

            if (response.status == 429) {
                // Only the pings wait: the stats come from another host, with a limit of its own
                Log.warn("bordic.xyz throttles the ping lookups (HTTP 429) - pausing them");
                throw new ApiThrottleException(false, response.headerSecondsAsMs("Retry-After"));
            }

            if (!response.isSuccess()) {
                throw new ApiRequestException("bordic.xyz ping API returned status code " + response.status);
            }

            return parseAveragePing(response.body);
        } catch (IOException ex) {
            throw new ApiRequestException("Unable to reach the bordic.xyz ping API (" + ex + ")");
        }
    }

    /**
     * Reads {@code {"success":true,"data":[{"timestamp":..,"avg":..}, ...]}} and returns the average
     * of the entry with the latest timestamp, whatever order the days come in.
     *
     * @throws ApiRequestException when the body is no answer at all, an error page say: that is worth
     *         asking again, unlike an answer that there is nothing
     */
    static int parseAveragePing(String body) throws ApiRequestException {
        JsonObject json = Json.parseObject(body);
        if (json == null) {
            throw new ApiRequestException("bordic.xyz ping API answered with no JSON object");
        }

        if (!json.has("success") || !json.get("success").isJsonPrimitive() || !json.get("success").getAsBoolean()
                || !json.has("data") || !json.get("data").isJsonArray()) {
            return NO_DATA;
        }

        int ping = NO_DATA;
        long newest = Long.MIN_VALUE;
        for (JsonElement element : json.getAsJsonArray("data")) {
            try {
                if (!element.isJsonObject()) {
                    continue;
                }

                JsonObject day = element.getAsJsonObject();
                if (!day.has("avg") || day.get("avg").isJsonNull()) {
                    continue;
                }

                long timestamp = day.has("timestamp") && !day.get("timestamp").isJsonNull()
                        ? day.get("timestamp").getAsLong()
                        : Long.MIN_VALUE + 1;
                int average = Math.round(day.get("avg").getAsFloat());
                if (average > 0 && timestamp > newest) {
                    newest = timestamp;
                    ping = average;
                }
            } catch (RuntimeException ignored) {
                // One malformed day does not spoil the others
            }
        }

        return ping;
    }
}
