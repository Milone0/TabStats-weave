package tabstats.config;

import java.util.Locale;

/** The ranks of a player, the lowest first. Each has what the ones before it have. */
public enum HypixelRank {
    NONE("No Rank"),
    VIP("VIP"),
    VIP_PLUS("VIP+"),
    MVP("MVP"),
    MVP_PLUS("MVP+"),
    MVP_PLUS_PLUS("MVP++");

    private final String label;

    HypixelRank(String label) {
        this.label = label;
    }

    public String getLabel() {
        return this.label;
    }

    public boolean includes(HypixelRank other) {
        return compareTo(other) >= 0;
    }

    /** @return the rank Hypixel writes that way, e.g. {@code MVP+}, or null */
    public static HypixelRank ofLabel(String label) {
        for (HypixelRank rank : values()) {
            if (rank.label.equalsIgnoreCase(label)) {
                return rank;
            }
        }
        return null;
    }

    /** @return null when none was chosen yet */
    static HypixelRank fromConfig(String value) {
        for (HypixelRank rank : values()) {
            if (rank.name().equals(value.trim().toUpperCase(Locale.ROOT))) {
                return rank;
            }
        }
        return null;
    }
}
