package tabstats.playerapi.api;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.apache.http.client.methods.HttpGet;
import tabstats.util.BedwarsMaps;
import tabstats.util.BuildInfo;
import tabstats.util.Handler;
import tabstats.util.Log;

import java.io.IOException;

/**
 * The Bed Wars maps and their generators as players keep them up to date on https://jaayminecraft.github.io/bedwars/.
 * Whatever goes wrong here, the mod goes on with the list it brings along.
 */
public final class BedwarsMapPage {
    private static final String DATA = "https://jaayminecraft.github.io/bedwars/data/";
    private static final String USER_AGENT = "TabStats/" + BuildInfo.VERSION;

    private BedwarsMapPage() {
    }

    /** Reads the page in the background. */
    public static void load() {
        Handler.asExecutor(() -> load("maps.json"));
        Handler.asExecutor(() -> load("seasonal_maps.json"));
    }

    private static void load(String file) {
        HttpGet request = new HttpGet(DATA + file);
        request.setHeader("Accept", "application/json");
        request.setHeader("User-Agent", USER_AGENT);
        try {
            Http.Response response = Http.execute(request);
            JsonArray maps = response.isSuccess() ? mapsIn(response.body) : null;
            if (maps == null) {
                Log.info("No Bed Wars maps in " + file + ", status " + response.status);
                return;
            }
            Log.info("Read " + BedwarsMaps.update(maps) + " Bed Wars maps from " + file);
        } catch (IOException ex) {
            Log.info("Could not load the Bed Wars maps of " + file + ": " + ex);
        }
    }

    /** The maps in a file, which are its content or under {@code maps}; null when there are none. */
    static JsonArray mapsIn(String body) {
        try {
            JsonElement parsed = new JsonParser().parse(body);
            if (parsed.isJsonObject()) {
                JsonObject object = parsed.getAsJsonObject();
                parsed = object.get("maps");
            }
            return parsed != null && parsed.isJsonArray() ? parsed.getAsJsonArray() : null;
        } catch (RuntimeException ex) {
            return null;
        }
    }
}
