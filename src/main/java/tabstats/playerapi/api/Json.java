package tabstats.playerapi.api;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

/** Reads the bodies the APIs answer with. */
public final class Json {
    private Json() {
    }

    /** A body as a JSON object, or null when it is empty or anything else - an HTML error page, say. */
    public static JsonObject parseObject(String body) {
        if (body == null || body.trim().isEmpty()) {
            return null;
        }

        try {
            JsonElement parsed = new JsonParser().parse(body);
            return parsed != null && parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
