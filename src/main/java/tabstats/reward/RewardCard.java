package tabstats.reward;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import tabstats.config.RewardKind;
import tabstats.config.RewardRanking;
import tabstats.util.ChatColor;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/** One of the cards a daily reward is picked from. */
public final class RewardCard {
    private static final List<String> RARITIES = Arrays.asList("COMMON", "RARE", "EPIC", "LEGENDARY");
    private static final ChatColor[] RARITY_COLORS =
            {ChatColor.WHITE, ChatColor.AQUA, ChatColor.LIGHT_PURPLE, ChatColor.GOLD};
    /** The names the website has for its games, where they are not just the constant in lower case. */
    private static final Map<String, String> GAMES = new HashMap<>();

    static {
        GAMES.put("BEDWARS", "Bed Wars");
        GAMES.put("SKYWARS", "SkyWars");
        GAMES.put("BATTLEGROUND", "Warlords");
        GAMES.put("GINGERBREAD", "Turbo Kart Racers");
        GAMES.put("LEGACY", "Classic");
        GAMES.put("MCGO", "Cops and Crims");
        GAMES.put("SPEEDUHC", "Speed UHC");
        GAMES.put("SUPER_SMASH", "Smash Heroes");
        GAMES.put("SURVIVAL_GAMES", "Blitz SG");
        GAMES.put("TNTGAMES", "TNT Games");
        GAMES.put("TRUE_COMBAT", "Crazy Walls");
        GAMES.put("UHC", "UHC");
        GAMES.put("VAMPIREZ", "VampireZ");
        GAMES.put("WALLS3", "Mega Walls");
    }

    private final String reward;
    private final String game;
    private final int amount;
    /** 0 for common up to 3 for legendary, -1 for one that is not known. */
    private final int rarity;
    /** Which cosmetic or housing block it is; empty for all else. */
    private final String item;

    private RewardCard(String reward, String game, int amount, int rarity, String item) {
        this.reward = reward;
        this.game = game;
        this.amount = amount;
        this.rarity = rarity;
        this.item = item;
    }

    static RewardCard of(JsonObject json) {
        String key = string(json, "key");
        return new RewardCard(string(json, "reward"), string(json, "gameType"), amount(json),
                RARITIES.indexOf(string(json, "rarity").toUpperCase(Locale.ROOT)),
                key.isEmpty() ? string(json, "package") : key);
    }

    private static String string(JsonObject json, String name) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    private static int amount(JsonObject json) {
        // The website counts these instead where there are any
        JsonElement list = json.get("intlist");
        if (list != null && list.isJsonArray() && list.getAsJsonArray().size() > 0) {
            return list.getAsJsonArray().size();
        }
        try {
            return (int) Double.parseDouble(string(json, "amount"));
        } catch (NumberFormatException ex) {
            return 0;
        }
    }

    /**
     * The card to pick: the kind that is ranked highest, of two of a kind the rarer one, then the
     * one with more in it.
     *
     * @return its index, which is also what the website knows it by
     */
    static int best(List<RewardCard> cards, RewardRanking ranking) {
        int best = 0;
        for (int i = 1; i < cards.size(); i++) {
            if (cards.get(i).isBetterThan(cards.get(best), ranking)) {
                best = i;
            }
        }
        return best;
    }

    private boolean isBetterThan(RewardCard other, RewardRanking ranking) {
        int place = ranking.placeOf(kind());
        int otherPlace = ranking.placeOf(other.kind());
        if (place != otherPlace) {
            return place < otherPlace;
        }
        return this.rarity != other.rarity ? this.rarity > other.rarity : this.amount > other.amount;
    }

    private RewardKind kind() {
        return RewardKind.of(this.reward, this.game);
    }

    /** For the chat, in the colour of its rarity: {@code 3,000 Duels Tokens}. */
    String describe() {
        ChatColor color = this.rarity < 0 ? ChatColor.WHITE : RARITY_COLORS[this.rarity];
        String count = this.amount > 0 ? String.format(Locale.ROOT, "%,d ", this.amount) : "";
        return color + count + name();
    }

    private String name() {
        switch (this.reward.toLowerCase(Locale.ROOT)) {
            case "coins":
                return gameName() + " Coins";
            case "tokens":
                return gameName() + " Tokens";
            case "adsense_token":
                return this.amount == 1 ? "Reward Token" : "Reward Tokens";
            case "experience":
                return "Hypixel EXP";
            case "dust":
                return "Mystery Dust";
            case "souls":
                return "SkyWars Souls";
            case "housing_package":
                return words(this.item.replace("specialoccasion_reward_card_skull_", "")) + " (Housing Block)";
            case "add_vanity":
                return words(this.item);
            default:
                return words(this.reward);
        }
    }

    private String gameName() {
        String known = GAMES.get(this.game.toUpperCase(Locale.ROOT));
        return known != null ? known : words(this.game);
    }

    /** {@code red_treasure_chest} as {@code Red Treasure Chest}. */
    private static String words(String constant) {
        StringBuilder words = new StringBuilder();
        for (String word : constant.toLowerCase(Locale.ROOT).split("_")) {
            if (!word.isEmpty()) {
                words.append(words.length() == 0 ? "" : " ").append(Character.toUpperCase(word.charAt(0))).append(word.substring(1));
            }
        }
        return words.length() == 0 ? "Unknown" : words.toString();
    }
}
