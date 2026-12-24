package tabstats.util;

/** The things of the player's own that are counted in Bed Wars. The names are stored in the history file. */
public enum BedwarsResult {
    WIN,
    LOSS,
    /** Kills and deaths that were not final, the way Hypixel counts them. */
    KILL,
    DEATH,
    FINAL_KILL,
    FINAL_DEATH,
    BED_BROKEN,
    BED_LOST
}
