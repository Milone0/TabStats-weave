package tabstats.config;

import java.util.Locale;

/**
 * Where cheater and sniper tags come from. Unlike the stats source any number of these can be on at
 * once: their tags are put together. Every one needs its own key, checked before it can be turned on.
 */
public enum TagSource {
    URCHIN("Urchin"),
    XADIA("Xadia");

    private final String displayName;

    TagSource(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return this.displayName;
    }

    /** How the source is written in config.json. */
    public String configValue() {
        return name().toLowerCase(Locale.ROOT);
    }

    /** The source config.json names, or null for anything unknown. */
    public static TagSource fromConfig(String value) {
        if (value == null) {
            return null;
        }

        String trimmed = value.trim();
        for (TagSource source : values()) {
            if (source.configValue().equalsIgnoreCase(trimmed)) {
                return source;
            }
        }
        return null;
    }
}
