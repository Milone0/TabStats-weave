package tabstats.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import tabstats.util.Gamemodes;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

/**
 * Tells which players are worth acting on: by a minimum per stat, each gamemode having its own, or by
 * their blacklist tags. What is done about them is up to the subclass, which has rules of its own.
 */
public abstract class PlayerRules {
    /** The stats a minimum can be set for in each gamemode, in the order the settings screen lists them. */
    private static final Map<String, String[]> RULE_STATS = new LinkedHashMap<>();

    static {
        RULE_STATS.put(Gamemodes.BEDWARS, new String[]{"STAR", "FKDR", "WLR", "WS", "FINALS", "WINS", "BBLR"});
        RULE_STATS.put(Gamemodes.SKYWARS, new String[]{"STAR", "KDR", "WLR", "KILLS", "WINS"});
        RULE_STATS.put(Gamemodes.DUELS, new String[]{"WLR", "WS", "BWS", "KILLS", "WINS"});
    }

    private static final String MATCH_ALL = "MatchAll";
    private static final String ALWAYS_SHOW_FLAGGED = "AlwaysShowFlagged";
    /** Bed Wars' minimums, from when there were no others; the other gamemodes' names follow it. */
    private static final String MINIMUMS = "Minimums";

    private final String tagsName;
    /** The tags that count where only tagged players do. */
    private final Set<TagKind> autoTags = TagKind.cheatersAndSnipers();
    private boolean matchAll;
    private boolean alwaysShowFlagged = true;
    /** Gamemode to stat key to minimum. A stat that is missing here is not a rule. */
    private final Map<String, Map<String, Double>> minimums = new LinkedHashMap<>();

    /** Which stats the source in use has nothing for. */
    private volatile Predicate<String> lacking = stat -> false;

    /** @param tagsName what the tags are called in config.json */
    PlayerRules(String tagsName) {
        this.tagsName = tagsName;
        for (String gamemode : RULE_STATS.keySet()) {
            this.minimums.put(gamemode, new LinkedHashMap<>());
        }
    }

    public static String[] ruleStats(String gamemode) {
        return RULE_STATS.get(gamemode).clone();
    }

    /** @param lacking is asked while the rules are locked, so it must not wait for another lock */
    public final void setLacking(Predicate<String> lacking) {
        this.lacking = lacking;
    }

    /** Whether the source in use never has anything for a stat, so that its minimum is skipped. */
    public final boolean isLacking(String stat) {
        return this.lacking.test(key(stat));
    }

    private static String minimumsName(String gamemode) {
        return Gamemodes.BEDWARS.equals(gamemode) ? MINIMUMS : MINIMUMS + Gamemodes.pretty(gamemode);
    }

    public synchronized boolean isAutoTag(TagKind kind) {
        return this.autoTags.contains(kind);
    }

    public synchronized void setAutoTag(TagKind kind, boolean enabled) {
        if (enabled) {
            this.autoTags.add(kind);
        } else {
            this.autoTags.remove(kind);
        }
    }

    /** Whether one of a player's tags is among those that count. */
    public synchronized boolean hasAutoTag(Set<TagKind> tags) {
        for (TagKind tag : tags) {
            if (this.autoTags.contains(tag)) {
                return true;
            }
        }
        return false;
    }

    public synchronized boolean isMatchAll() {
        return this.matchAll;
    }

    public synchronized void setMatchAll(boolean matchAll) {
        this.matchAll = matchAll;
    }

    public synchronized boolean isAlwaysShowFlagged() {
        return this.alwaysShowFlagged;
    }

    public synchronized void setAlwaysShowFlagged(boolean alwaysShowFlagged) {
        this.alwaysShowFlagged = alwaysShowFlagged;
    }

    /** The minimum for a stat, or null when that stat is no rule. */
    public synchronized Double getMinimum(String gamemode, String stat) {
        return this.minimums.get(gamemode).get(key(stat));
    }

    /** Sets a minimum; null, or a value below zero, removes the rule. */
    public synchronized void setMinimum(String gamemode, String stat, Double minimum) {
        String key = key(stat);
        if (minimum == null || minimum < 0 || minimum.isNaN() || minimum.isInfinite()) {
            this.minimums.get(gamemode).remove(key);
        } else {
            this.minimums.get(gamemode).put(key, minimum);
        }
    }

    /**
     * @param values  the player's stats as numbers, keyed by stat key; a stat the player has no
     *                number for is simply absent
     * @param flagged nicked, or tagged by a blacklist
     */
    public synchronized boolean isGood(String gamemode, Map<String, Double> values, boolean flagged) {
        if (flagged && this.alwaysShowFlagged) {
            return true;
        }

        return !hasMinimums(gamemode) || !goodStats(gamemode, values).isEmpty();
    }

    /** The stats that make a player good: those that reach their minimum, or none where every rule has to be met and one is not. */
    public synchronized Set<String> goodStats(String gamemode, Map<String, Double> values) {
        Map<String, Double> rules = this.minimums.get(gamemode);
        Set<String> reached = new HashSet<>();
        int counting = 0;
        for (Map.Entry<String, Double> rule : rules.entrySet()) {
            if (isLacking(rule.getKey())) {
                continue;
            }
            counting++;
            Double value = values == null ? null : values.get(rule.getKey());
            if (value != null && value >= rule.getValue()) {
                reached.add(rule.getKey());
            }
        }
        return this.matchAll && reached.size() < counting ? Collections.emptySet() : reached;
    }

    /**
     * Whether there is any rule for a gamemode. Without one, everybody is good. One that is skipped is a rule all
     * the same: with no other, nobody is good, rather than everybody.
     */
    public synchronized boolean hasMinimums(String gamemode) {
        return !this.minimums.get(gamemode).isEmpty();
    }

    /** Adds the rules to what is written to config.json. */
    final synchronized void writeRules(Map<String, Object> out) {
        List<String> tags = new ArrayList<>();
        for (TagKind tag : this.autoTags) {
            tags.add(tag.name());
        }
        out.put(this.tagsName, tags);
        out.put(MATCH_ALL, this.matchAll);
        out.put(ALWAYS_SHOW_FLAGGED, this.alwaysShowFlagged);
        for (Map.Entry<String, Map<String, Double>> entry : this.minimums.entrySet()) {
            out.put(minimumsName(entry.getKey()), new LinkedHashMap<>(entry.getValue()));
        }
    }

    /** Reads what {@link #writeRules} wrote. */
    final synchronized void loadRules(JsonObject object) {
        loadAutoTags(object.get(this.tagsName));
        this.matchAll = bool(object, MATCH_ALL, this.matchAll);
        this.alwaysShowFlagged = bool(object, ALWAYS_SHOW_FLAGGED, this.alwaysShowFlagged);
        for (String gamemode : this.minimums.keySet()) {
            loadMinimums(gamemode, object.get(minimumsName(gamemode)));
        }
    }

    private void loadMinimums(String gamemode, JsonElement stored) {
        if (stored == null || !stored.isJsonObject()) {
            return;
        }

        this.minimums.get(gamemode).clear();
        for (Map.Entry<String, JsonElement> entry : stored.getAsJsonObject().entrySet()) {
            JsonElement value = entry.getValue();
            if (value == null || !value.isJsonPrimitive()) {
                continue;
            }

            try {
                setMinimum(gamemode, entry.getKey(), value.getAsDouble());
            } catch (RuntimeException ignored) {
                // not a number - that rule is dropped
            }
        }
    }

    /** A stored list replaces the default one entirely, so a tag that was switched off stays off. */
    private void loadAutoTags(JsonElement stored) {
        if (stored == null || !stored.isJsonArray()) {
            return;
        }

        this.autoTags.clear();
        JsonArray tags = stored.getAsJsonArray();
        for (JsonElement tag : tags) {
            TagKind kind = tag.isJsonPrimitive() ? TagKind.fromConfig(tag.getAsString()) : null;
            if (kind != null) {
                this.autoTags.add(kind);
            }
        }
    }

    static boolean bool(JsonObject object, String name, boolean fallback) {
        JsonElement element = object.get(name);
        if (element == null || !element.isJsonPrimitive()) {
            return fallback;
        }

        try {
            return element.getAsBoolean();
        } catch (RuntimeException ex) {
            return fallback;
        }
    }

    private static String key(String stat) {
        return stat == null ? "" : stat.trim().toUpperCase(Locale.ROOT);
    }
}
