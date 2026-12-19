package tabstats.config;

import java.util.Locale;

/** Where the stats of other players come from. Picked under /tabstats -> Stats Source. */
public enum StatsSource {
    /** The bordic.xyz cache of Hypixel's data: no key needed, but up to a day old and no winstreaks. */
    BORDIC("Bordic"),
    /** Hypixel itself, with the player's own API key: live and complete. */
    HYPIXEL("Hypixel API");

    private final String displayName;

    StatsSource(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return this.displayName;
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
