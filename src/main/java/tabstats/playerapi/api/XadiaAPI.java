package tabstats.playerapi.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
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
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * The Xadia blacklist: {@code POST /v1/players} with {@code {"players":[...],"verified_only":..}}
 * and the key in {@code X-API-Key}, answered with one entry per asked player:
 * {@code {"results":[{"query":..,"found":..,"tags":[{"type","label","reason","verified"}]}]}}.
 */
public class XadiaAPI {
    private static final String PLAYERS_ENDPOINT = "https://xadia.club/v1/players";
    private static final String USER_AGENT = "TabStats/" + BuildInfo.VERSION;
    private static final int MAX_BATCH_SIZE = 100;
    /** Asked for when a key is checked. Any player does. */
    private static final String PROBE_UUID = "069a79f444e94726a5befca90e38aaf5";

    /** One tag Xadia has on a player. {@code verified} is null for a tag type nobody verifies. */
    public static final class XadiaTag {
        private final String type;
        private final String label;
        private final String reason;
        private final Boolean verified;

        XadiaTag(String type, String label, String reason, Boolean verified) {
            this.type = type;
            this.label = label;
            this.reason = reason;
            this.verified = verified;
        }

        public String getType() {
            return this.type;
        }

        public String getLabel() {
            return this.label;
        }

        public String getReason() {
            return this.reason;
        }

        public Boolean getVerified() {
            return this.verified;
        }
    }

    /**
     * @param uuids compact UUIDs
     * @return every asked UUID that Xadia answered for, with its tags - none for a clean player
     */
    public Map<String, List<XadiaTag>> fetchTags(String apiKey, Collection<String> uuids, boolean verifiedOnly)
            throws ApiRequestException, BadJsonException {
        String key = apiKey == null ? "" : apiKey.trim();
        if (key.isEmpty() || uuids == null || uuids.isEmpty()) {
            return Collections.emptyMap();
        }

        Set<String> ids = new LinkedHashSet<>();
        for (String uuid : uuids) {
            String id = normalize(uuid);
            if (!id.isEmpty()) {
                ids.add(id);
            }
        }

        List<String> all = new ArrayList<>(ids);
        Map<String, List<XadiaTag>> results = new LinkedHashMap<>();
        for (int start = 0; start < all.size(); start += MAX_BATCH_SIZE) {
            List<String> chunk = all.subList(start, Math.min(start + MAX_BATCH_SIZE, all.size()));
            Answer answer = post(key, chunk, verifiedOnly);
            if (answer.status < 200 || answer.status >= 300) {
                throw new ApiRequestException(describe(answer.status));
            }
            results.putAll(parse(answer.body));
        }
        return results;
    }

    /** Asks Xadia about one player to see whether it takes the key. Blocks; run it off the client thread. */
    public static KeyCheck checkKey(String apiKey) {
        String key = apiKey == null ? "" : apiKey.trim();
        if (key.isEmpty()) {
            return KeyCheck.INVALID;
        }

        try {
            int status = post(key, Collections.singletonList(PROBE_UUID), true).status;
            if ((status >= 200 && status < 300) || status == 429) {
                // A throttled key is a key Xadia knows
                return KeyCheck.VALID;
            }
            return status == 401 || status == 403 ? KeyCheck.INVALID : KeyCheck.UNREACHABLE;
        } catch (ApiRequestException ex) {
            return KeyCheck.UNREACHABLE;
        }
    }

    private static final class Answer {
        private final int status;
        private final String body;

        private Answer(int status, String body) {
            this.status = status;
            this.body = body;
        }
    }

    private static Answer post(String key, List<String> ids, boolean verifiedOnly) throws ApiRequestException {
        JsonArray players = new JsonArray();
        for (String id : ids) {
            players.add(new JsonPrimitive(id));
        }
        JsonObject payload = new JsonObject();
        payload.add("players", players);
        payload.addProperty("verified_only", verifiedOnly);

        HttpPost request = new HttpPost(PLAYERS_ENDPOINT);
        request.setHeader("Accept", "application/json");
        request.setHeader("User-Agent", USER_AGENT);
        // A header rather than a query parameter, so the key never ends up in a logged URL
        request.setHeader("X-API-Key", key);
        request.setEntity(new StringEntity(payload.toString(), ContentType.APPLICATION_JSON));

        try (CloseableHttpResponse response = Http.CLIENT.execute(request)) {
            HttpEntity entity = response.getEntity();
            String body = entity == null ? "" : EntityUtils.toString(entity, StandardCharsets.UTF_8);
            return new Answer(response.getStatusLine().getStatusCode(), body);
        } catch (IOException ex) {
            throw new ApiRequestException("Unable to reach the Xadia API (" + ex + ")");
        }
    }

    private static String describe(int status) {
        switch (status) {
            case 401:
                return "Xadia API key is invalid (401)";
            case 403:
                return "Xadia API key is locked or lacks permission (403)";
            case 429:
                return "Xadia API is throttling requests (429)";
            default:
                return "Xadia API returned status code " + status;
        }
    }

    /** The answer for every player in it, keyed by compact UUID. */
    static Map<String, List<XadiaTag>> parse(String body) throws BadJsonException {
        JsonArray results;
        try {
            JsonElement root = new JsonParser().parse(body);
            JsonElement array = root != null && root.isJsonObject() ? root.getAsJsonObject().get("results") : null;
            if (array == null || !array.isJsonArray()) {
                throw new BadJsonException();
            }
            results = array.getAsJsonArray();
        } catch (RuntimeException ex) {
            throw new BadJsonException();
        }

        Map<String, List<XadiaTag>> parsed = new LinkedHashMap<>();
        for (JsonElement element : results) {
            if (!element.isJsonObject()) {
                continue;
            }

            JsonObject player = element.getAsJsonObject();
            String query = string(player, "query");
            if (query == null || query.trim().isEmpty()) {
                continue;
            }

            List<XadiaTag> tags = new ArrayList<>();
            JsonElement found = player.get("found");
            JsonElement tagArray = player.get("tags");
            boolean isFound = found != null && found.isJsonPrimitive() && found.getAsBoolean();
            if (isFound && tagArray != null && tagArray.isJsonArray()) {
                for (JsonElement tagElement : tagArray.getAsJsonArray()) {
                    if (!tagElement.isJsonObject()) {
                        continue;
                    }
                    JsonObject tag = tagElement.getAsJsonObject();
                    String type = string(tag, "type");
                    if (type == null || type.trim().isEmpty()) {
                        continue;
                    }
                    String label = string(tag, "label");
                    JsonElement verified = tag.get("verified");
                    tags.add(new XadiaTag(
                            type.trim().toLowerCase(Locale.ROOT),
                            label == null ? type : label,
                            string(tag, "reason"),
                            verified == null || !verified.isJsonPrimitive() ? null : verified.getAsBoolean()));
                }
            }
            parsed.put(normalize(query), tags);
        }
        return parsed;
    }

    private static String string(JsonObject object, String key) {
        JsonElement element = object.get(key);
        return element == null || !element.isJsonPrimitive() ? null : element.getAsString();
    }

    /** Xadia knows players by compact lowercase UUID. */
    static String normalize(String uuid) {
        return uuid == null ? "" : uuid.trim().replace("-", "").toLowerCase(Locale.ROOT);
    }
}
