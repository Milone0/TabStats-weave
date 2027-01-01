package tabstats.util;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/** The maps known of a gamemode, by the modes they are for. A map can be for several modes. */
public final class GameMaps {
    /** The name of each map by its {@link #key}. */
    private final Map<String, String> names = new TreeMap<>();
    /** The keys of each mode's maps by the name of the mode. */
    private final Map<String, Set<String>> modes = new LinkedHashMap<>();

    GameMaps() {
    }

    /** The maps of a gamemode, or null when none are known. */
    public static GameMaps of(String gamemode) {
        if (Gamemodes.BEDWARS.equals(gamemode)) {
            return BedwarsMaps.list();
        }
        return Gamemodes.SKYWARS.equals(gamemode) ? SkywarsMaps.LIST : null;
    }

    GameMaps copy() {
        GameMaps copy = new GameMaps();
        copy.names.putAll(this.names);
        this.modes.forEach((mode, keys) -> copy.modes.put(mode, new HashSet<>(keys)));
        return copy;
    }

    /** A map that is there already keeps its spelling. */
    GameMaps add(String mode, String... maps) {
        Set<String> keys = this.modes.computeIfAbsent(mode, name -> new HashSet<>());
        for (String map : maps) {
            keys.add(key(map));
            this.names.putIfAbsent(key(map), map);
        }
        return this;
    }

    /** Every map, by name. */
    public List<String> names() {
        List<String> sorted = new ArrayList<>(this.names.values());
        Collections.sort(sorted);
        return sorted;
    }

    public List<String> modes() {
        return new ArrayList<>(this.modes.keySet());
    }

    public boolean isKnown(String map) {
        return this.names.containsKey(key(map));
    }

    /** @param mode one of {@link #modes} */
    public boolean isFor(String map, String mode) {
        return this.modes.get(mode).contains(key(map));
    }

    /** A map's name without what may be typed differently: case, spaces and signs. */
    public static String key(String map) {
        StringBuilder key = new StringBuilder();
        for (char c : map.toLowerCase(Locale.ROOT).toCharArray()) {
            if (Character.isLetterOrDigit(c)) {
                key.append(c);
            }
        }
        return key.toString();
    }
}
