package tabstats.util;

/**
 * The maps of SkyWars, without those retired, from https://hypixel.net/threads/1823467/ as of 2026-12-07. Normal and
 * Insane share theirs. The wiki has Sandwars in Mini, the thread does not, so it is in both. A map missing here can still be blacklisted by its name.
 */
final class SkywarsMaps {
    static final GameMaps LIST = new GameMaps()
            .add("Solo & Doubles",
                    "Aegis", "Aelle", "Aku", "Ancient", "Aquacrown", "Aquarius", "Arkose", "Arule", "Atlas",
                    "Atuin", "Aurora", "Barros", "Basket", "Bastion", "Beetle", "Blossom", "Bonsai", "Cacti",
                    "Candle Rush", "Candylane", "Canopy", "Causeway", "Chateau", "Checkered Manor", "Chronos",
                    "Citadel", "Clearing", "Congestion", "Cookie Fest", "Craboab", "Crumble", "Crystal Source",
                    "Dawn", "Deadland", "Deserted Dunes", "Desolate", "Desserted Island", "Dire", "Dwarven",
                    "Egg Isle", "Eggville", "Elven", "Embercell", "Embers", "Entangled", "Farmers Dozen",
                    "Farmstead", "Felkenheart", "Firelink Shrine", "Forest", "Forgotten", "Fossil", "Fragment",
                    "Frostbound", "Frostgard", "Frosting", "Frosty", "Frozen Shire", "Fruitcake", "Garage",
                    "Garden Bed", "Garland", "Garrison", "Glacier", "Glazed", "Graveyard", "Hanabira",
                    "Hanging Gardens", "Harmony", "Heaven Palace", "Helios", "Hibiscus", "Honeycomb",
                    "Ice Bourne", "Iceberg", "Jacko Malice", "Jagged", "Jinzhou", "Kingdom", "Kiryu", "Kraken",
                    "Lake Attack", "Long Island", "Martian", "Memorial", "Metari Temple", "Mont Golball",
                    "Mothership", "Mountain Top", "Mushroom Vale", "Mushy", "Mythic", "Mythos", "Neapolitan",
                    "Nian", "Nightmare", "Niu", "Nomad", "Oberon Towers", "Oceana", "Offering", "Onionring",
                    "Onionring 2", "Overfall", "Palette", "Paradise", "Pit Stop", "Plateau", "Plathohoho",
                    "Pralines", "Pyrois", "Radis", "Railroad", "Railwork", "Redfang", "Roots", "Rustic",
                    "Sacrifice", "Sanctuary", "Sanctum", "Sandwars", "Scaremorial", "Selene", "Sentinel",
                    "Shaohao", "Shire", "Shoompa", "Siege", "Simiao", "Skychurch", "Steampunk", "Strata",
                    "Stronghold", "Submerged", "Sugar Rush", "Summorial", "Sunken", "Tain", "Teatime",
                    "Toadstool", "Towers", "Trepid", "Tribal", "Tribute", "Triffids", "Tundra", "Ukishima",
                    "Undead Isle", "Undergrowth", "Verglas", "Villa", "Waititi", "Waterways", "Winter Retreat",
                    "Winterhelm", "Witch's Brew", "Workshop", "Wrapping", "Wreath")
            .add("Mini",
                    "Agni Temple", "Alter", "Arbor", "Battlement", "Charging", "Chateau", "Coherence",
                    "Copper Cliff", "Cozy Cabin", "Fallen Kingdom", "Fortress", "Horizon", "Industry",
                    "Network", "Pitfall", "Reef", "Sandwars", "Scorched", "Southvine", "Swamp", "Vestige", "Vinecove")
            .add("Mega",
                    "Anchored", "Aqueduct", "Arx Citadel", "Dwarf Fortress", "Finale", "Hontori", "Maereen",
                    "Magnolite", "Marooned", "Mega Shire", "Northern", "Oasis", "Onset", "Sandbox", "Shrooms",
                    "Templar");

    private SkywarsMaps() {
    }
}
