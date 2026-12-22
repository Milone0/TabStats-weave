package tabstats.config;

import java.util.EnumSet;
import java.util.Set;

/**
 * What a blacklist tag says about a player, whichever source it is from - most serious first, which
 * is also the order tags of different sources are compared in.
 */
public enum TagKind {
    CONFIRMED_CHEATER("Confirmed Cheater"),
    BLATANT_CHEATER("Blatant / Hacker"),
    CLOSET_CHEATER("Closet / Risky"),
    SNIPER("Sniper"),
    POSSIBLE_SNIPER("Possible Sniper"),
    LEGIT_SNIPER("Legit Sniper"),
    CAUTION("Caution / Replays"),
    ACCOUNT("Account / Alt"),
    OTHER("Info / Other");

    private final String displayName;

    TagKind(String displayName) {
        this.displayName = displayName;
    }

    public String getDisplayName() {
        return this.displayName;
    }

    public boolean isWorseThan(TagKind other) {
        return compareTo(other) < 0;
    }

    /** The cheater and sniper tags; the rest are no accusation. */
    static Set<TagKind> cheatersAndSnipers() {
        return EnumSet.range(CONFIRMED_CHEATER, LEGIT_SNIPER);
    }

    /** By the name config.json stores, or null for none. */
    static TagKind fromConfig(String name) {
        for (TagKind kind : values()) {
            if (kind.name().equalsIgnoreCase(name == null ? "" : name.trim())) {
                return kind;
            }
        }
        return null;
    }
}
