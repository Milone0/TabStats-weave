package tabstats.util;

/**
 * The things of the player's own that are counted. The finals and beds are Bed Wars only. The names are stored in the history files.
 */
public enum GameResult {
    WIN,
    LOSS,
    /** In Bed Wars the kills and deaths that were not final, the way Hypixel counts them. */
    KILL,
    DEATH,
    FINAL_KILL,
    FINAL_DEATH,
    BED_BROKEN,
    BED_LOST
}
