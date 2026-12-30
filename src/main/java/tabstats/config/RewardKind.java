package tabstats.config;

import java.util.Locale;

/**
 * What a card of the daily reward can hold, as ranked under /tabstats -> Quality of Life -> Auto
 * Claim Reward. The order here is the ranking to start with.
 */
public enum RewardKind {
    /** The moustache emote, the treasure gesture and the suit: only on legendary cards, and only once each. */
    COSMETICS("Cosmetics"),
    /** Each is another go at the cards. */
    REWARD_TOKENS("Reward Tokens"),
    EXPERIENCE("Hypixel EXP"),
    BEDWARS("Bed Wars Coins"),
    SKYWARS("SkyWars Coins"),
    DUELS("Duels Coins"),
    SOULS("SkyWars Souls"),
    DUST("Mystery Dust"),
    OTHER_COINS("Other Coins"),
    HOUSING("Housing Blocks"),
    BOXES("Mystery Boxes");

    private final String label;

    RewardKind(String label) {
        this.label = label;
    }

    /** Short enough for half of the smallest screen. */
    public String getLabel() {
        return this.label;
    }

    /**
     * @param reward what the card holds as the website names it, e.g. {@code coins}
     * @param game the game the coins are for, e.g. {@code BEDWARS}; empty for all else
     * @return null for something that is not known here
     */
    public static RewardKind of(String reward, String game) {
        switch (reward.toLowerCase(Locale.ROOT)) {
            case "add_vanity":
                return COSMETICS;
            case "adsense_token":
                return REWARD_TOKENS;
            case "experience":
                return EXPERIENCE;
            case "souls":
                return SOULS;
            case "dust":
                return DUST;
            case "housing_package":
                return HOUSING;
            case "mystery_box":
            case "gift_box":
                return BOXES;
            case "coins":
            case "tokens":
                return ofGame(game);
            default:
                return null;
        }
    }

    private static RewardKind ofGame(String game) {
        switch (game.toUpperCase(Locale.ROOT)) {
            case "BEDWARS":
                return BEDWARS;
            case "SKYWARS":
                return SKYWARS;
            case "DUELS":
                return DUELS;
            default:
                return OTHER_COINS;
        }
    }

    static RewardKind fromConfig(String value) {
        for (RewardKind kind : values()) {
            if (kind.name().equalsIgnoreCase(value.trim())) {
                return kind;
            }
        }
        return null;
    }
}
