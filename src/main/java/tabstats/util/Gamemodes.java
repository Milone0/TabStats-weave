package tabstats.util;

import net.minecraft.client.Minecraft;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.Scoreboard;

import java.util.Locale;

/**
 * Resolves the Hypixel game the client is currently in from the scoreboard sidebar title,
 * which is the only signal the mod has. Returns one of the gamemode names the stat classes
 * are keyed by, or null for anything else (main lobbies, unsupported games).
 */
public final class Gamemodes {

    public static final String BEDWARS = "BEDWARS";
    public static final String SKYWARS = "SKYWARS";
    public static final String DUELS = "DUELS";

    private Gamemodes() {
    }

    /** The gamemode a command is about, by its name without the slash, or null when it is not one of ours. */
    public static String fromCommand(String name) {
        switch (name.toLowerCase(Locale.ROOT)) {
            case "bw":
                return BEDWARS;
            case "sw":
                return SKYWARS;
            case "duels":
                return DUELS;
            default:
                return null;
        }
    }

    /** The gamemode's name the way Hypixel writes it. */
    public static String pretty(String gamemode) {
        switch (gamemode) {
            case BEDWARS:
                return "Bed Wars";
            case SKYWARS:
                return "SkyWars";
            default:
                return "Duels";
        }
    }

    public static String resolve(Scoreboard scoreboard) {
        if (scoreboard == null) {
            return null;
        }

        ScoreObjective sidebarObjective = scoreboard.getObjectiveInDisplaySlot(1);
        if (sidebarObjective == null) {
            return null;
        }

        String stripped = ChatColor.stripColor(sidebarObjective.getDisplayName());
        if (stripped == null) {
            return null;
        }

        String normalized = stripped.replace(" ", "").toUpperCase(Locale.ROOT);
        if (BEDWARS.equals(normalized) || DUELS.equals(normalized) || SKYWARS.equals(normalized)) {
            return normalized;
        }

        return null;
    }

    /**
     * Whether the client is somewhere the mod has anything to do: inside a supported game or the
     * pre-game lobby that leads into it. Anywhere else - the main lobby, and just as importantly a
     * game lobby, which titles its sidebar with the game name exactly like the game does - the mod
     * stays out of the way instead of spending API calls on a crowd whose stats it never shows.
     *
     * <p>The sidebar title says which game; {@link HypixelLocation} says whether this is the game
     * or the lobby in front of it.
     */
    public static boolean inSupportedGame() {
        return resolveCurrent() != null && HypixelLocation.inGame();
    }

    /** Whether the client is in a game of this gamemode, or the pre-game lobby of one. */
    public static boolean isIn(String gamemode) {
        return gamemode.equals(resolveCurrent()) && HypixelLocation.inGame();
    }

    /** Same as {@link #resolve(Scoreboard)} for the scoreboard the client is looking at right now. */
    public static String resolveCurrent() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) {
            return null;
        }

        return resolve(mc.thePlayer.getWorldScoreboard());
    }
}
