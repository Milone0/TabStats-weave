package tabstats.config;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/** Where the stats of other players come from. Picked under /tabstats -> Stats Source. */
public enum StatsSource {
    /** The bordic.xyz cache of Hypixel's data: no key needed, but up to a day old and no winstreaks. */
    BORDIC("Bordic"),
    /** Hypixel itself, with the player's own API key: live and complete. */
    HYPIXEL("Hypixel API");

    /** Winstreaks and the active Duels title: missing there, or too old to say anything. */
    private static final List<String> NOT_ON_BORDIC = Arrays.asList("WS", "BWS", "TITLE");

    private final String displayName;

    StatsSource(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return this.displayName;
    }

    /** Whether this source never has anything for a column, so that there is no use in drawing it. */
    public boolean lacks(String columnKey) {
        return this == BORDIC && NOT_ON_BORDIC.contains(columnKey);
    }

    /** How config.json spells it. */
    public String configValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The source config.json names, or null for a value this version does not know. */
    public static StatsSource fromConfig(String value) {
        if (value == null) {
            return null;
        }

        String wanted = value.trim();
        for (StatsSource source : values()) {
            if (source.name().equalsIgnoreCase(wanted)) {
                return source;
            }
        }
        return null;
    }
}
