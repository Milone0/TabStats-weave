package tabstats.playerapi.api.games.duels;

/** How the gamemode in a Duels title is shown, under each of the names Hypixel uses for it. */
public enum DuelsModes {
    ALL_MODES("Overall"),
    OVERALL("Overall"),
    UHC("UHC"),
    NO_DEBUFF("No-Debuff"),
    POTION("No-Debuff"),
    SUMO("Sumo"),
    CLASSIC("Classic"),
    COMBO("Combo"),
    BOW("Bow"),
    SKYWARS("Skywars"),
    SW("Skywars"),
    BLITZ("Blitz"),
    MEGAWALLS("Mega Walls"),
    MEGA_WALLS("Mega Walls"),
    MW("Mega Walls"),
    BOWSPLEEF("Bow Spleef"),
    TNT_GAMES("Bow Spleef"),
    BRIDGE("Bridge"),
    BOXING("Boxing"),
    OP("OP"),
    PARKOUR("Parkour");

    private final String name;

    DuelsModes(String name) {
        this.name = name;
    }

    public String getName() {
        return this.name;
    }
}
