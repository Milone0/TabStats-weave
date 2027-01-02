package tabstats.util;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * The maps of Bed Wars, the modes they are for, and which of them have slow generators. Hypixel tells the name of a map alone, so this is
 * a list of its own, from https://jaayminecraft.github.io/bedwars/ as of 2026-12-03. What that page has now is added
 * to it with every start. A map missing here can still be blacklisted by its name.
 */
public final class BedwarsMaps {
    private static final String SOLO_DOUBLES = "Solo & Doubles";
    private static final String THREES_FOURS = "3s & 4s";

    private static final GameMaps BUILT_IN = new GameMaps()
            .add(SOLO_DOUBLES,
                    "Acropolis", "Acropora", "Aetius", "Airshow", "Amazon", "Ambush", "Apollo", "Aqil",
                    "Arcade", "Arid", "Ashfire", "Atlas Prime", "Babylon", "Beldam", "Bio-Hazard", "Blitzen",
                    "Bloom", "Blossom", "Cascade", "Casita", "Cliffside", "Clutch", "Crogorm", "Crypt",
                    "Darkened", "Deadwood", "Dinner Time", "Dockyard", "Dragon Light", "Dragonstar", "Duye",
                    "Easter Basket", "Easter Garden", "Echo Ruins", "Egg Factory", "Egg Hunt", "Fireplace",
                    "Frosted", "Fruitbrawl", "Gateway", "Gelato", "Ghoulish", "Glacier", "Harvest",
                    "Highland Peaks", "Hollow", "Hollow Hills", "Impere", "Ironclad", "Keep", "Lighthouse",
                    "Lightstone", "Lotice", "Lotus", "Lucky Rush", "Meadow", "Meso", "Mirage", "Montipora",
                    "Nebuc", "Nutcracker", "Ominosity", "Orbit", "Orchestra", "Pantheon", "Pavilion",
                    "Pernicious", "Playground", "Polygon", "Retreat", "Rooftop", "Rooted", "Sanctum",
                    "Scareshow", "Scorched Sands", "Screamway", "Serenity", "Siege", "Silver Birch", "Sky Rise",
                    "Slothmas", "Slumber", "Snails", "Snowy Square", "Solace", "Speedway", "Station",
                    "Steampumpkin", "Steampunk", "Sunflower", "Sweet Wonderland", "Symphonic", "Terraced",
                    "Tidings", "Tinselbury", "Toro", "Trick or Yeet", "Turtle Cove", "Tuzi", "Urban Plaza",
                    "Vigilante", "Waterfall", "Yue", "Zarzul")
            .add(THREES_FOURS,
                    "Alaric", "Antenna", "Aquarium", "Archway", "Artemis", "Ashore", "Beeeee", "Blizzard Bay",
                    "Boardwalk", "Boletum", "Bucket Bay", "Build Site", "Bunnywars", "Burrow", "Carapace",
                    "Carrot Patch", "Catalyst", "Cauldron", "Chained", "Chalk Cliffs", "Coastal", "Comet",
                    "Crimson", "Daolong", "Deposit", "Dreamgrove", "Eastwood", "Egg Run", "Enchanted",
                    "Extinction", "Fang Outpost", "Fort Doon", "Foxtrots", "Frogiton", "Gingerbread",
                    "Gingerbread Town", "Gone Fishing", "Grave", "Graveship", "Grotto", "Harvesting", "Haven",
                    "Hell Temple", "Holmgang", "Horizon", "Infinite", "Invasion", "Jurassic", "Katsu", "Kubo",
                    "Lasagne", "Lectus", "Loft", "Lost Temple", "Manor Royale", "Mortuus", "Mystery",
                    "Nostalgia", "Obelisk", "Orchid", "Paladin", "Paradox", "Pharaoh", "Planet 98",
                    "Pool Party", "Pumpkin Bay", "Raze", "Relic", "Rigged", "Rise", "Salmon Bay", "Sanctuary",
                    "Sandcastle", "Santa's Rush", "Seraph", "Shark Attack", "Shipment", "Shipwreck",
                    "Sky Festival", "Snowkeep", "Springtide", "Stilted", "Stonekeep", "Swashbuckle", "Temple",
                    "Tengshe", "Terminal", "Tigris", "Toy Box", "Toy Factory", "Treenan", "Unchained",
                    "Unturned", "Usagi", "Whiskers", "Witch's Bog", "Yandi", "Zen Plaza");

    /** Iron comes at a third of the usual speed. Only maps for Solo and Doubles have that. */
    private static final Set<String> SLOW = keys(
            "Airshow", "Amazon", "Ashfire", "Crypt", "Dragonstar", "Fruitbrawl", "Glacier", "Ironclad", "Orchestra",
            "Scareshow", "Screamway", "Solace", "Speedway", "Steampumpkin", "Steampunk", "Symphonic", "Waterfall");
    /** Slow in Solo, but not in Doubles. */
    private static final Set<String> SLOW_IN_SOLO = keys(
            "Lotice", "Lotus", "Rooftop");

    /** What a map's name on the page may look like: nothing that could colour or overflow a button. */
    private static final Pattern NAME = Pattern.compile("[\\p{L}\\p{N}][\\p{L}\\p{N} '.&!-]{0,31}");
    /** Far more than there are. */
    private static final int MAX_MAPS = 1000;

    /** Replaced as a whole and never changed, as the page is read on another thread. */
    private static volatile Known known = new Known(BUILT_IN, SLOW, SLOW_IN_SOLO);

    private static final class Known {
        final GameMaps maps;
        final Set<String> slow;
        final Set<String> slowInSolo;

        Known(GameMaps maps, Set<String> slow, Set<String> slowInSolo) {
            this.maps = maps;
            this.slow = slow;
            this.slowInSolo = slowInSolo;
        }
    }

    private BedwarsMaps() {
    }

    static GameMaps list() {
        return known.maps;
    }

    /**
     * Adds the maps of the page, and takes over the speeds it names. No map is taken away, and what cannot be read is skipped.
     *
     * @return how many maps could be read
     */
    public static synchronized int update(JsonArray page) {
        GameMaps maps = known.maps.copy();
        Set<String> slow = new HashSet<>(known.slow);
        Set<String> slowInSolo = new HashSet<>(known.slowInSolo);
        int read = 0;
        for (JsonElement element : page) {
            if (read >= MAX_MAPS) {
                break;
            }
            if (!element.isJsonObject()) {
                continue;
            }
            JsonObject map = element.getAsJsonObject();
            // A reskin has the map it is made from behind its name: Blitzen (Lighthouse)
            String name = text(map, "name").replaceFirst("\\s*\\(.*", "").trim();
            String mode = text(map, "mode");
            boolean solo = mode.equals("Solos/Doubles");
            if (!NAME.matcher(name).matches() || !solo && !mode.equals("3s/4s")) {
                continue;
            }
            maps.add(solo ? SOLO_DOUBLES : THREES_FOURS, name);
            read++;
            if (solo) {
                readSpeed(GameMaps.key(name), text(map, "gen"), slow, slowInSolo);
            }
        }
        known = new Known(maps, slow, slowInSolo);
        return read;
    }

    /** @param gen such as {@code Slow Iron}, {@code Slow (Solos), Medium (Doubles)} or {@code None}, with forum codes in it */
    private static void readSpeed(String key, String gen, Set<String> slow, Set<String> slowInSolo) {
        String speed = gen.replaceAll("\\[[^]]*]", "").trim().toLowerCase(Locale.ROOT);
        boolean isSlow = speed.startsWith("slow");
        if (!isSlow && !speed.startsWith("medium") && !speed.startsWith("fast")) {
            return;
        }
        slow.remove(key);
        slowInSolo.remove(key);
        if (isSlow) {
            (speed.contains("(solos)") ? slowInSolo : slow).add(key);
        }
    }

    private static String text(JsonObject json, String name) {
        JsonElement value = json.get(name);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : "";
    }

    /** For the recording. */
    public static String describe() {
        Known now = known;
        return now.maps.names().size() + " maps, slow " + new java.util.TreeSet<>(now.slow) + ", in solo " + new java.util.TreeSet<>(now.slowInSolo);
    }

    /** Back to the maps the mod brings along. */
    static synchronized void reset() {
        known = new Known(BUILT_IN, SLOW, SLOW_IN_SOLO);
    }

    /** @param mode as {@code /locraw} names it */
    public static boolean isSlow(String map, String mode) {
        if (map == null || mode == null) {
            return false;
        }
        String upper = mode.toUpperCase(Locale.ROOT);
        // Rush begins with the generators upgraded
        if (!upper.startsWith("BEDWARS_EIGHT_") || upper.endsWith("_RUSH")) {
            return false;
        }
        return isSlow(map) || upper.startsWith("BEDWARS_EIGHT_ONE") && isSlowInSoloOnly(map);
    }

    /** Whether a map is slow in Solo and Doubles alike. */
    public static boolean isSlow(String map) {
        return known.slow.contains(GameMaps.key(map));
    }

    public static boolean isSlowInSoloOnly(String map) {
        return known.slowInSolo.contains(GameMaps.key(map));
    }

    private static Set<String> keys(String... names) {
        Set<String> keys = new HashSet<>();
        for (String name : names) {
            keys.add(GameMaps.key(name));
        }
        return keys;
    }
}
