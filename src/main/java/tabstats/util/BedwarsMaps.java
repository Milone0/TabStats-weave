package tabstats.util;

import java.util.HashSet;
import java.util.Locale;
import java.util.Set;

/**
 * The maps of Bed Wars, the modes they are for, and which of them have slow generators. Hypixel tells the name of a map alone, so this is
 * a list of its own, from https://jaayminecraft.github.io/bedwars/ as of 2026-12-03. A map missing here can still
 * be blacklisted by its name.
 */
public final class BedwarsMaps {
    static final GameMaps LIST = new GameMaps()
            .add("Solo & Doubles",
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
            .add("3s & 4s",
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

    private BedwarsMaps() {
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
        return SLOW.contains(GameMaps.key(map)) || upper.startsWith("BEDWARS_EIGHT_ONE") && isSlowInSoloOnly(map);
    }

    /** Whether a map is slow in Solo and Doubles alike. */
    public static boolean isSlow(String map) {
        return SLOW.contains(GameMaps.key(map));
    }

    public static boolean isSlowInSoloOnly(String map) {
        return SLOW_IN_SOLO.contains(GameMaps.key(map));
    }

    private static Set<String> keys(String... names) {
        Set<String> keys = new HashSet<>();
        for (String name : names) {
            keys.add(GameMaps.key(name));
        }
        return keys;
    }
}
