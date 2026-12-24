package tabstats.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import tabstats.util.Gamemodes;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * How {@code /bw shout}, {@code /sw shout} and {@code /duels shout} decide who is worth telling the team about, and whether it runs on its
 * own when a game starts.
 *
 * <p>A player is "good" when they reach the minimum of at least one rule - or of every rule, when
 * {@link #isMatchAll()} is set. A stat without a minimum is no rule at all, and with no rules left
 * everyone counts as good. Nicked and blacklist-tagged players can be let through regardless, since
 * a nick hides exactly the stats the rules would look at. Each gamemode has minimums of its own; the
 * rest holds for all, and auto shout runs in Bed Wars only.
 */
public final class ShoutSettings {
    /** The stats a minimum can be set for in each gamemode, in the order the settings screen lists them. */
    private static final Map<String, String[]> RULE_STATS = new LinkedHashMap<>();

    static {
        RULE_STATS.put(Gamemodes.BEDWARS, new String[]{"STAR", "FKDR", "WLR", "WS", "FINALS", "WINS", "BBLR"});
        RULE_STATS.put(Gamemodes.SKYWARS, new String[]{"STAR", "KDR", "WLR", "KILLS", "WINS"});
        RULE_STATS.put(Gamemodes.DUELS, new String[]{"WLR", "WS", "BWS", "KILLS", "WINS"});
    }

    private static final String AUTO_SHOUT = "AutoShout";
    private static final String AUTO_SHOUT_IN_SOLO = "AutoShoutInSolo";
    private static final String AUTO_TAGGED_ONLY = "AutoShoutTaggedOnly";
    private static final String AUTO_TAGS = "AutoShoutTags";
    private static final String INCLUDE_OWN_TEAM = "IncludeOwnTeam";
    private static final String MATCH_ALL = "MatchAll";
    private static final String ALWAYS_SHOW_FLAGGED = "AlwaysShowFlagged";
    /** Bed Wars' minimums, from when there were no others; the other gamemodes' names follow it. */
    private static final String MINIMUMS = "Minimums";

    private boolean autoShout;
    /** Off by default: Solo has no team chat, so the whole game would read along. */
    private boolean autoShoutInSolo;
    private boolean autoTaggedOnly;
    /** The tags that count while auto shout is about tagged players only. */
    private final Set<TagKind> autoTags = TagKind.cheatersAndSnipers();
    private boolean includeOwnTeam;
    private boolean matchAll;
    private boolean alwaysShowFlagged = true;
    /** Gamemode to stat key to minimum. A stat that is missing here is not a rule. */
    private final Map<String, Map<String, Double>> minimums = new LinkedHashMap<>();

    public ShoutSettings() {
        for (String gamemode : RULE_STATS.keySet()) {
            this.minimums.put(gamemode, new LinkedHashMap<>());
        }
        setMinimum(Gamemodes.BEDWARS, "STAR", 400.0);
        setMinimum(Gamemodes.BEDWARS, "FKDR", 3.0);
        setMinimum(Gamemodes.SKYWARS, "STAR", 15.0);
        setMinimum(Gamemodes.SKYWARS, "KDR", 3.0);
        setMinimum(Gamemodes.DUELS, "WLR", 3.0);
    }

    public static String[] ruleStats(String gamemode) {
        return RULE_STATS.get(gamemode).clone();
    }

    private static String minimumsName(String gamemode) {
        return Gamemodes.BEDWARS.equals(gamemode) ? MINIMUMS : MINIMUMS + Gamemodes.pretty(gamemode);
    }

    public synchronized boolean isAutoShout() {
        return this.autoShout;
    }

    public synchronized void setAutoShout(boolean autoShout) {
        this.autoShout = autoShout;
    }

    /** Whether auto shout, when it is on, runs in Solo as well. */
    public synchronized boolean isAutoShoutInSolo() {
        return this.autoShoutInSolo;
    }

    public synchronized void setAutoShoutInSolo(boolean autoShoutInSolo) {
        this.autoShoutInSolo = autoShoutInSolo;
    }

    /** Whether auto shout goes by blacklist tags alone, instead of by who is good. */
    public synchronized boolean isAutoTaggedOnly() {
        return this.autoTaggedOnly;
    }

    public synchronized void setAutoTaggedOnly(boolean autoTaggedOnly) {
        this.autoTaggedOnly = autoTaggedOnly;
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

    /** Whether one of a player's tags is among those auto shout reports. */
    public synchronized boolean hasAutoTag(Set<TagKind> tags) {
        for (TagKind tag : tags) {
            if (this.autoTags.contains(tag)) {
                return true;
            }
        }
        return false;
    }

    public synchronized boolean isIncludeOwnTeam() {
        return this.includeOwnTeam;
    }

    public synchronized void setIncludeOwnTeam(boolean includeOwnTeam) {
        this.includeOwnTeam = includeOwnTeam;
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

        Map<String, Double> rules = this.minimums.get(gamemode);
        if (rules.isEmpty()) {
            return true;
        }

        for (Map.Entry<String, Double> rule : rules.entrySet()) {
            Double value = values == null ? null : values.get(rule.getKey());
            boolean reached = value != null && value >= rule.getValue();
            if (reached && !this.matchAll) {
                return true;
            }
            if (!reached && this.matchAll) {
                return false;
            }
        }

        return this.matchAll;
    }

    /** Shape written to config.json. */
    public synchronized Map<String, Object> toSerializable() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(AUTO_SHOUT, this.autoShout);
        out.put(AUTO_SHOUT_IN_SOLO, this.autoShoutInSolo);
        out.put(AUTO_TAGGED_ONLY, this.autoTaggedOnly);
        List<String> tags = new ArrayList<>();
        for (TagKind tag : this.autoTags) {
            tags.add(tag.name());
        }
        out.put(AUTO_TAGS, tags);
        out.put(INCLUDE_OWN_TEAM, this.includeOwnTeam);
        out.put(MATCH_ALL, this.matchAll);
        out.put(ALWAYS_SHOW_FLAGGED, this.alwaysShowFlagged);
        for (Map.Entry<String, Map<String, Double>> entry : this.minimums.entrySet()) {
            out.put(minimumsName(entry.getKey()), new LinkedHashMap<>(entry.getValue()));
        }
        return out;
    }

    /**
     * Reads what {@link #toSerializable()} wrote. Anything missing keeps its default; a stored
     * set of minimums replaces the default one entirely, so a rule that was removed stays removed.
     */
    public synchronized void loadFrom(JsonObject object) {
        if (object == null) {
            return;
        }

        this.autoShout = bool(object, AUTO_SHOUT, this.autoShout);
        this.autoShoutInSolo = bool(object, AUTO_SHOUT_IN_SOLO, this.autoShoutInSolo);
        this.autoTaggedOnly = bool(object, AUTO_TAGGED_ONLY, this.autoTaggedOnly);
        loadAutoTags(object.get(AUTO_TAGS));
        this.includeOwnTeam = bool(object, INCLUDE_OWN_TEAM, this.includeOwnTeam);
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

    private static boolean bool(JsonObject object, String name, boolean fallback) {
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
