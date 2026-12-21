package tabstats.playerapi.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import com.google.gson.JsonPrimitive;
import org.apache.http.HttpEntity;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.entity.ContentType;
import org.apache.http.entity.StringEntity;
import org.apache.http.util.EntityUtils;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.BadJsonException;
import tabstats.util.BuildInfo;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.stream.Collectors;

/**
 * Minimal helper for the Urchin batch tag endpoint. The only things TabStats cares about are
 * the report type, its reason, and when it was added.
 */
public class UrchinAPI {
    /** Batch lookup by UUID. The old https://urchin.ws/player endpoint is gone; the domain is parked. */
    private static final String PLAYERS_ENDPOINT = "https://api.urchin.gg/v3/players";
    private static final String USER_AGENT = "TabStats-Urchin/" + BuildInfo.VERSION;
    /** Urchin processes at most this many UUIDs per request and silently drops the rest. */
    private static final int MAX_BATCH_SIZE = 100;
    private static final DateTimeFormatter DATE_FORMAT = DateTimeFormatter.ISO_LOCAL_DATE;

    /**
     * Issues a POST to {@value #PLAYERS_ENDPOINT} with the requested UUIDs and converts the response
     * into lightweight {@link UrchinReport} instances. Only Urchin report categories enumerated in
     * {@link UrchinReportType} are retained.
     *
     * @param apiKey    Urchin API key
     * @param usernames Player UUIDs (without dashes) to check
     * @return Map keyed by UUID containing zero or more hits
     */
    public Map<String, List<UrchinReport>> fetchPlayerReports(String apiKey, Collection<String> usernames)
            throws ApiRequestException, BadJsonException {
        if (apiKey == null || apiKey.trim().isEmpty() || usernames == null || usernames.isEmpty()) {
            return Collections.emptyMap();
        }

        List<String> normalizedUsernames = usernames.stream()
                .filter(Objects::nonNull)
                .map(String::trim)
                .filter(name -> !name.isEmpty())
                .distinct()
                .collect(Collectors.toList());

        if (normalizedUsernames.isEmpty()) {
            return Collections.emptyMap();
        }

        Map<String, List<UrchinReport>> results = new LinkedHashMap<>();
        for (int start = 0; start < normalizedUsernames.size(); start += MAX_BATCH_SIZE) {
            List<String> chunk = normalizedUsernames.subList(start, Math.min(start + MAX_BATCH_SIZE, normalizedUsernames.size()));

            JsonObject payload = new JsonObject();
            JsonArray uuidArray = new JsonArray();
            for (String uuid : chunk) {
                uuidArray.add(new JsonPrimitive(uuid));
            }
            payload.add("uuids", uuidArray);

            JsonObject response = execute(apiKey.trim(), payload.toString());
            results.putAll(parsePlayerReports(response, chunk));
        }
        return results;
    }

    /** Asked for when a key is checked. Any player does. */
    private static final String PROBE_UUID = "069a79f444e94726a5befca90e38aaf5";

    /** Asks Urchin about one player to see whether it takes the key. Blocks; run it off the client thread. */
    public static KeyCheck checkKey(String apiKey) {
        String key = apiKey == null ? "" : apiKey.trim();
        if (key.isEmpty()) {
            return KeyCheck.INVALID;
        }

        JsonObject payload = new JsonObject();
        JsonArray uuids = new JsonArray();
        uuids.add(new JsonPrimitive(PROBE_UUID));
        payload.add("uuids", uuids);

        try (CloseableHttpResponse response = Http.CLIENT.execute(playersRequest(key, payload.toString()))) {
            EntityUtils.consumeQuietly(response.getEntity());
            int status = response.getStatusLine().getStatusCode();
            if ((status >= 200 && status < 300) || status == 429) {
                return KeyCheck.VALID;
            }
            return status == 401 || status == 403 ? KeyCheck.INVALID : KeyCheck.UNREACHABLE;
        } catch (IOException ex) {
            return KeyCheck.UNREACHABLE;
        }
    }

    /** A batch lookup of the players in {@code body}, as both the lookup and the key check send it. */
    private static HttpPost playersRequest(String apiKey, String body) {
        HttpPost request = new HttpPost(PLAYERS_ENDPOINT);
        request.setHeader("Accept", "application/json");
        request.setHeader("User-Agent", USER_AGENT);
        // A header rather than a query parameter, so the key never ends up in a logged URL
        request.setHeader("X-API-Key", apiKey);
        request.setEntity(new StringEntity(body, ContentType.APPLICATION_JSON));
        return request;
    }

    private JsonObject execute(String apiKey, String body) throws ApiRequestException, BadJsonException {
        HttpPost request = playersRequest(apiKey, body);

        try (CloseableHttpResponse response = Http.CLIENT.execute(request)) {
            int statusCode = response.getStatusLine().getStatusCode();
            HttpEntity entity = response.getEntity();
            String responseBody = entity == null ? "" : EntityUtils.toString(entity, StandardCharsets.UTF_8);
            JsonObject payload = parseObject(responseBody);

            if (statusCode >= 200 && statusCode < 300) {
                if (payload == null) {
                    throw new BadJsonException("Urchin answered with no JSON object (HTTP " + statusCode + ")");
                }
                return payload;
            }

            /*
             * The status first: a throttle or an outage often comes as an error page rather than
             * JSON, and is still a throttle or an outage - not a bad answer.
             */
            String errorMessage = "Urchin API returned status code " + statusCode;
            if (statusCode == 401) {
                // An unknown key gets a 401 with an empty body
                errorMessage = "Urchin API key is invalid (401)";
            } else if (statusCode == 403) {
                errorMessage = "Urchin API key is locked or lacks permission (403)";
            } else if (statusCode == 429) {
                errorMessage = "Urchin API is throttling requests (429)";
            }
            if (payload != null) {
                if (payload.has("message") && payload.get("message").isJsonPrimitive()) {
                    errorMessage = payload.get("message").getAsString();
                } else if (payload.has("error") && payload.get("error").isJsonPrimitive()) {
                    errorMessage = payload.get("error").getAsString();
                }
            }
            throw new ApiRequestException(errorMessage);
        } catch (IOException ex) {
            throw new ApiRequestException("Unable to reach the Urchin API (" + ex + ")");
        }
    }

    /** A body as a JSON object, or null when it is empty or anything else - an HTML error page, say. */
    static JsonObject parseObject(String body) {
        if (body == null || body.trim().isEmpty()) {
            return null;
        }

        try {
            JsonElement parsed = new JsonParser().parse(body);
            return parsed != null && parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (JsonParseException ex) {
            return null;
        }
    }

    /**
     * The reports per requested player. Only players Urchin lists under {@code players} carry
     * reports; whoever it leaves out of that object has none.
     *
     * @throws BadJsonException when there is no {@code players} object at all. That answer says
     *         nothing about anybody, and taking it as "no reports" would mark every player clean
     *         for the rest of the session, since a player who has an answer is not asked again.
     */
    static Map<String, List<UrchinReport>> parsePlayerReports(JsonObject payload, List<String> requestedUsernames)
            throws BadJsonException {
        if (payload == null || !payload.has("players") || !payload.get("players").isJsonObject()) {
            throw new BadJsonException("Urchin answered without a \"players\" object");
        }

        Map<String, List<UrchinReport>> results = requestedUsernames.stream()
                .collect(Collectors.toMap(name -> name, name -> Collections.emptyList(), (a, b) -> a, java.util.LinkedHashMap::new));

        JsonObject players = payload.getAsJsonObject("players");
        for (Map.Entry<String, JsonElement> entry : players.entrySet()) {
            if (!entry.getValue().isJsonArray()) {
                continue;
            }

            JsonArray reports = entry.getValue().getAsJsonArray();
            List<UrchinReport> parsedReports = new ArrayList<>();
            for (JsonElement reportElement : reports) {
                if (!reportElement.isJsonObject()) {
                    continue;
                }
                UrchinReport report = toReport(reportElement.getAsJsonObject());
                if (report != null) {
                    parsedReports.add(report);
                }
            }

            results.put(entry.getKey(), parsedReports);
        }

        return results;
    }

    private static UrchinReport toReport(JsonObject reportObject) {
        if (reportObject == null) {
            return null;
        }

        UrchinReportType type = UrchinReportType.fromWireValue(
                getString(reportObject, "tag_type", getString(reportObject, "type", null)));
        if (type == null) {
            return null;
        }

        String addedOn = formatAddedOn(reportObject.get("added_on"));
        String reason = getString(reportObject, "reason", "");
        return new UrchinReport(type, addedOn, reason);
    }

    /** {@code added_on} is a Unix timestamp in milliseconds; turned into a plain date. */
    private static String formatAddedOn(JsonElement element) {
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return "";
        }
        JsonPrimitive primitive = element.getAsJsonPrimitive();
        if (primitive.isNumber()) {
            try {
                return Instant.ofEpochMilli(primitive.getAsLong()).atZone(ZoneId.systemDefault()).format(DATE_FORMAT);
            } catch (RuntimeException ex) {
                return "";
            }
        }
        return primitive.getAsString();
    }

    private static String getString(JsonObject object, String key, String fallback) {
        if (object == null || key == null || !object.has(key)) {
            return fallback;
        }
        JsonElement element = object.get(key);
        if (element == null || element.isJsonNull() || !element.isJsonPrimitive()) {
            return fallback;
        }
        try {
            String value = element.getAsString();
            return value == null ? fallback : value;
        } catch (UnsupportedOperationException ex) {
            return fallback;
        }
    }

    /**
     * All Urchin report types.
     */
    public enum UrchinReportType {
        SNIPER("sniper"),
        POSSIBLE_SNIPER("possible_sniper"),
        LEGIT_SNIPER("legit_sniper"),
        CONFIRMED_CHEATER("confirmed_cheater"),
        BLATANT_CHEATER("blatant_cheater"),
        CLOSET_CHEATER("closet_cheater"),
        CAUTION("caution"),
        REPLAYS_NEEDED("replays_needed"),
        ACCOUNT("account"),
        INFO("info");

        private final String wireValue;

        UrchinReportType(String wireValue) {
            this.wireValue = wireValue;
        }

        static UrchinReportType fromWireValue(String value) {
            if (value == null || value.trim().isEmpty()) {
                return null;
            }

            String normalized = value.trim().toLowerCase(Locale.ROOT);
            for (UrchinReportType type : values()) {
                if (type.wireValue.equals(normalized)) {
                    return type;
                }
            }
            return null;
        }
    }

    /**
     * Lightweight DTO for a single Urchin report entry.
     */
    public static final class UrchinReport {
        private final UrchinReportType type;
        private final String addedOn;
        private final String reason;

        UrchinReport(UrchinReportType type, String addedOn, String reason) {
            this.type = type;
            this.addedOn = addedOn == null ? "" : addedOn;
            this.reason = reason == null ? "" : reason;
        }

        public UrchinReportType getType() {
            return type;
        }

        public String getAddedOn() {
            return addedOn;
        }

        public String getReason() {
            return reason;
        }
    }
}
