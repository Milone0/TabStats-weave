package tabstats.config;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import tabstats.util.BedwarsMaps;
import tabstats.util.GameMaps;
import tabstats.util.Gamemodes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Whether a pre-game lobby is left for another one, because of its map or of who waits in it, and which maps and
 * players those are. The players are told as for auto shout, but by minimums and tags of its own.
 */
public final class RequeueSettings extends PlayerRules {
    private static final String ENABLED = "Enabled";
    private static final String PLAYERS = "Players";
    private static final String MAPS = "Maps";
    /** What {@link #loadFrom} may put right, all at once. */
    static final List<String> SWITCHES = Collections.unmodifiableList(Arrays.asList(ENABLED, PLAYERS, MAPS));
    private static final String SLOW_GENERATORS = "SlowGenerators";
    /** Bed Wars' maps, and the start of the name for those of SkyWars. */
    private static final String MAP_BLACKLIST = "MapBlacklist";
    private static final String TAGGED_ONLY = "TaggedOnly";
    private static final String TAGS = "Tags";

    private boolean enabled;
    /**
     * What counts while this is on, and what comes back when it is switched on again: at least one of the two.
     * Both at first, as each does nothing before there is a rule for it or a map on the list.
     */
    private boolean players = true;
    private boolean maps = true;
    private boolean slowGenerators;
    /** Gamemode to the blacklisted maps by {@link GameMaps#key}, as they are written. Some names are in both gamemodes. */
    private final Map<String, Map<String, String>> mapBlacklists = new LinkedHashMap<>();
    private boolean taggedOnly;

    public RequeueSettings() {
        super(TAGS);
        this.mapBlacklists.put(Gamemodes.BEDWARS, new TreeMap<>());
        this.mapBlacklists.put(Gamemodes.SKYWARS, new TreeMap<>());
        // Higher than for a shout: worth a warning is not yet worth another lobby
        setMinimum(Gamemodes.BEDWARS, "FKDR", 10.0);
        setMinimum(Gamemodes.SKYWARS, "KDR", 5.0);
        setMinimum(Gamemodes.DUELS, "WLR", 5.0);
    }

    public synchronized boolean isEnabled() {
        return this.enabled;
    }

    public synchronized void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Whether players count: never while all of it is off. */
    public synchronized boolean isPlayers() {
        return this.enabled && this.players;
    }

    /** Switching it on switches auto requeue on, and switching the last of the two off switches that off. */
    public synchronized void setPlayers(boolean players) {
        setCounting(players, isMaps());
    }

    /** Whether maps count: never while all of it is off. */
    public synchronized boolean isMaps() {
        return this.enabled && this.maps;
    }

    /** As {@link #setPlayers}. */
    public synchronized void setMaps(boolean maps) {
        setCounting(isPlayers(), maps);
    }

    private void setCounting(boolean players, boolean maps) {
        this.enabled = players || maps;
        // With neither left, the last one is remembered for when it is switched on again
        if (this.enabled) {
            this.players = players;
            this.maps = maps;
        }
    }

    /** Whether every Bed Wars map with slow generators counts as blacklisted. */
    public synchronized boolean isSlowGenerators() {
        return this.slowGenerators;
    }

    public synchronized void setSlowGenerators(boolean slowGenerators) {
        this.slowGenerators = slowGenerators;
    }

    public synchronized boolean isMapBlacklisted(String gamemode, String map) {
        Map<String, String> blacklist = this.mapBlacklists.get(gamemode);
        return blacklist != null && blacklist.containsKey(GameMaps.key(map));
    }

    /** @param gamemode Bed Wars or SkyWars */
    public synchronized void setMapBlacklisted(String gamemode, String map, boolean blacklisted) {
        String key = GameMaps.key(map);
        if (key.isEmpty()) {
            return;
        }
        if (blacklisted) {
            this.mapBlacklists.get(gamemode).put(key, map.trim());
        } else {
            this.mapBlacklists.get(gamemode).remove(key);
        }
    }

    /** The maps blacklisted by name, in alphabetical order. */
    public synchronized List<String> getMapBlacklist(String gamemode) {
        return new ArrayList<>(this.mapBlacklists.get(gamemode).values());
    }

    /**
     * Why a map is one to get away from, or null when it is not.
     *
     * @param map  null when not known
     * @param mode as {@code /locraw} names it
     */
    public synchronized String mapReason(String gamemode, String map, String mode) {
        if (!this.maps || map == null) {
            return null;
        }
        if (isMapBlacklisted(gamemode, map)) {
            return "blacklisted";
        }
        return this.slowGenerators && BedwarsMaps.isSlow(map, mode) ? "slow generators" : null;
    }

    /** Whether only blacklist tags count, instead of who is good. */
    public synchronized boolean isTaggedOnly() {
        return this.taggedOnly;
    }

    public synchronized void setTaggedOnly(boolean taggedOnly) {
        this.taggedOnly = taggedOnly;
    }

    /**
     * Whether a player is one to get away from.
     *
     * @param flagged nicked, or tagged by a blacklist
     */
    public synchronized boolean isDodged(String gamemode, Map<String, Double> values, boolean flagged, Set<TagKind> tags) {
        if (!this.players) {
            return false;
        }
        if (this.taggedOnly) {
            return hasAutoTag(tags);
        }
        // With no rule at all everybody would be good, and no lobby would do
        return hasMinimums(gamemode) ? isGood(gamemode, values, flagged) : flagged && isAlwaysShowFlagged();
    }

    /** The stats that make a player one to get away from; empty when it is for a tag or nick alone. */
    public synchronized Set<String> dodgedStats(String gamemode, Map<String, Double> values) {
        return this.taggedOnly ? Collections.emptySet() : goodStats(gamemode, values);
    }

    /** Whether a tag can be what makes a player one to get away from. */
    public synchronized boolean isFlagCounting() {
        return this.taggedOnly || isAlwaysShowFlagged();
    }

    /** Shape written to config.json. */
    synchronized Map<String, Object> toSerializable() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(ENABLED, this.enabled);
        out.put(PLAYERS, this.players);
        out.put(MAPS, this.maps);
        out.put(SLOW_GENERATORS, this.slowGenerators);
        for (String gamemode : this.mapBlacklists.keySet()) {
            out.put(blacklistName(gamemode), getMapBlacklist(gamemode));
        }
        out.put(TAGGED_ONLY, this.taggedOnly);
        writeRules(out);
        return out;
    }

    /** Reads what {@link #toSerializable()} wrote. Anything missing keeps its default. */
    synchronized void loadFrom(JsonObject object) {
        if (object == null) {
            return;
        }

        this.enabled = bool(object, ENABLED, this.enabled);
        this.players = bool(object, PLAYERS, this.players);
        this.maps = bool(object, MAPS, this.maps);
        if (!this.players && !this.maps) {
            // From when the three were switched apart from each other: nothing counted, so it was off
            this.enabled = false;
            this.players = true;
            this.maps = true;
        }
        this.slowGenerators = bool(object, SLOW_GENERATORS, this.slowGenerators);
        for (String gamemode : this.mapBlacklists.keySet()) {
            loadMapBlacklist(gamemode, object.get(blacklistName(gamemode)));
        }
        this.taggedOnly = bool(object, TAGGED_ONLY, this.taggedOnly);
        loadRules(object);
    }

    private void loadMapBlacklist(String gamemode, JsonElement stored) {
        if (stored == null || !stored.isJsonArray()) {
            return;
        }
        this.mapBlacklists.get(gamemode).clear();
        for (JsonElement map : stored.getAsJsonArray()) {
            if (map.isJsonPrimitive()) {
                setMapBlacklisted(gamemode, map.getAsString(), true);
            }
        }
    }

    private static String blacklistName(String gamemode) {
        return Gamemodes.BEDWARS.equals(gamemode) ? MAP_BLACKLIST : MAP_BLACKLIST + Gamemodes.pretty(gamemode);
    }
}
