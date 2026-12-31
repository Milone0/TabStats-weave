package tabstats.util;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * The maps of Bed Wars, and which of them have slow generators. Hypixel tells the name of a map alone, so this is
 * a list of its own, from https://jaayminecraft.github.io/bedwars/ as of 2026-12-03. A map missing here can still
 * be blacklisted by its name.
 */
public final class BedwarsMaps {
    private static final List<String> NAMES = Collections.unmodifiableList(Arrays.asList(
            "Acropolis", "Acropora", "Aetius", "Airshow", "Alaric", "Amazon", "Ambush", "Antenna", "Apollo", "Aqil",
            "Aquarium", "Arcade", "Archway", "Arid", "Artemis", "Ashfire", "Ashore", "Atlas Prime", "Babylon",
            "Beeeee", "Beldam", "Bio-Hazard", "Blitzen", "Blizzard Bay", "Bloom", "Blossom", "Boardwalk", "Boletum",
            "Bucket Bay", "Build Site", "Bunnywars", "Burrow", "Carapace", "Carrot Patch", "Cascade", "Casita",
            "Catalyst", "Cauldron", "Chained", "Chalk Cliffs", "Cliffside", "Clutch", "Coastal", "Comet", "Crimson",
            "Crogorm", "Crypt", "Cryptic", "Daolong", "Darkened", "Deadwood", "Deposit", "Dinner Time", "Dockyard",
            "Dragon Light", "Dragonstar", "Dreamgrove", "Duye", "Easter Basket", "Easter Garden", "Eastwood",
            "Echo Ruins", "Egg Factory", "Egg Hunt", "Egg Run", "Enchanted", "Extinction", "Fang Outpost",
            "Fireplace", "Fort Doon", "Foxtrots", "Frogiton", "Frosted", "Fruitbrawl", "Gateway", "Gelato",
            "Ghoulish", "Gingerbread", "Gingerbread Town", "Glacier", "Gone Fishing", "Grave", "Graveship", "Grotto",
            "Harvest", "Harvesting", "Haven", "Hell Temple", "Highland Peaks", "Hollow", "Hollow Hills", "Holmgang",
            "Horizon", "Impere", "Infinite", "Invasion", "Invicta", "Ironclad", "Jurassic", "Katsu", "Keep", "Kubo",
            "Lasagne", "Lectus", "Lighthouse", "Lightstone", "Loft", "Lost Temple", "Lotice", "Lotus", "Lucky Rush",
            "Manor Royale", "Meadow", "Meso", "Mirage", "Montipora", "Mortuus", "Mystery", "Nebuc", "Nostalgia",
            "Nutcracker", "Obelisk", "Ominosity", "Orbit", "Orchestra", "Orchid", "Paladin", "Pantheon", "Paradox",
            "Pavilion", "Pernicious", "Pharaoh", "Planet 98", "Playground", "Polygon", "Pool Party", "Pumpkin Bay",
            "Raze", "Relic", "Retreat", "Rigged", "Rise", "Rooftop", "Rooted", "Ruins", "Salmon Bay", "Sanctuary",
            "Sanctum", "Sandcastle", "Santa's Rush", "Scareshow", "Scorched Sands", "Screamway", "Seraph", "Serenity",
            "Shark Attack", "Shipment", "Shipwreck", "Siege", "Silver Birch", "Sky Festival", "Sky Rise", "Slothmas",
            "Slumber", "Snails", "Snowkeep", "Snowy Square", "Solace", "Speedway", "Springtide", "Station",
            "Steampumpkin", "Steampunk", "Stilted", "Stonekeep", "Sunflower", "Swashbuckle", "Sweet Wonderland",
            "Symphonic", "Temple", "Tengshe", "Terminal", "Terraced", "Tidings", "Tigris", "Tinselbury", "Toro",
            "Toy Box", "Toy Factory", "Treenan", "Trick or Yeet", "Turtle Cove", "Tuzi", "Unchained", "Unturned",
            "Urban Plaza", "Usagi", "Vigilante", "Waterfall", "Whiskers", "Witch's Bog", "Yandi", "Yue", "Zarzul",
            "Zen Plaza"));

    /** Iron comes at a third of the usual speed. Only maps for Solo and Doubles have that. */
    private static final Set<String> SLOW = keys(
            "Airshow", "Amazon", "Ashfire", "Crypt", "Dragonstar", "Fruitbrawl", "Glacier", "Ironclad", "Orchestra",
            "Scareshow", "Screamway", "Solace", "Speedway", "Steampumpkin", "Steampunk", "Symphonic", "Waterfall");
    /** Slow in Solo, but not in Doubles. */
    private static final Set<String> SLOW_IN_SOLO = keys(
            "Lotice", "Lotus", "Rooftop");

    private BedwarsMaps() {
    }

    /** Every map known, by name. */
    public static List<String> names() {
        return NAMES;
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
        return SLOW.contains(key(map)) || upper.startsWith("BEDWARS_EIGHT_ONE") && isSlowInSoloOnly(map);
    }

    /** Whether a map is slow in Solo and Doubles alike. */
    public static boolean isSlow(String map) {
        return SLOW.contains(key(map));
    }

    public static boolean isSlowInSoloOnly(String map) {
        return SLOW_IN_SOLO.contains(key(map));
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

    private static Set<String> keys(String... names) {
        Set<String> keys = new HashSet<>();
        for (String name : names) {
            keys.add(key(name));
        }
        return keys;
    }
}
