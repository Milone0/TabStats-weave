package tabstats.util;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Keeps the names of those who wrote in chat before Hypixel said whether this is a game. That takes over a
 * second after joining, and who wrote until then may not write again.
 */
public final class HeldNames {
    /** As many as the tab list can show. In a place that turns out to be none, they only wait to be dropped. */
    static final int MAX_NAMES = 80;

    private final Map<String, String> names = new LinkedHashMap<>();
    private int worldId;

    /** @param worldId of {@link GameState}: who was held in another world is dropped */
    public void hold(String name, int worldId) {
        enterWorld(worldId);
        if (this.names.size() < MAX_NAMES) {
            this.names.putIfAbsent(key(name), name);
        }
    }

    /** They left again. */
    public void drop(String name) {
        this.names.remove(key(name));
    }

    public void clear() {
        this.names.clear();
    }

    /** Hands out who is held, in the order they wrote. Call as soon as this is known to be a game. */
    public List<String> take(int worldId) {
        enterWorld(worldId);
        List<String> taken = new ArrayList<>(this.names.values());
        this.names.clear();
        return taken;
    }

    private void enterWorld(int id) {
        if (id != this.worldId) {
            this.worldId = id;
            this.names.clear();
        }
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
