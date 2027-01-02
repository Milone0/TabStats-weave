package tabstats.listener;

import tabstats.command.GameStatsCommand;
import tabstats.config.ModConfig;
import tabstats.util.Gamemodes;
import tabstats.util.Handler;
import tabstats.util.HypixelLocation;
import tabstats.recorder.Recorder;
import tabstats.util.SessionStats;

import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

/**
 * Writes the stats of whoever names the player in the chat of a gamemode's main lobby, the way that
 * gamemode's command does: {@code /bw} in a Bed Wars lobby, {@code /duels} in a Duels one. Not in the
 * pre-game lobby of a game, nor in the game. The {@link ChatListener} hands over the messages, on the
 * client thread.
 */
final class MentionStats {
    /** Someone who keeps writing the name does not get their stats written every time. */
    static final long AGAIN_MS = 60_000L;

    /** When the stats of a player were last written, by gamemode and name. */
    private final Map<String, Long> shown = new HashMap<>();

    void offer(String sender, String message, long now) {
        // The sidebar names the gamemode in a game as well, so Hypixel has to have said that this is none
        if (!ModConfig.getInstance().isMentionStatsEnabled() || !HypixelLocation.inLobby()) {
            return;
        }

        String gamemode = Gamemodes.resolveCurrent();
        GameStatsCommand command = GameStatsCommand.of(gamemode);
        if (command == null || !SessionStats.isMentioned(message)) {
            return;
        }
        boolean due = isDue(gamemode, sender, now);
        Recorder.write("mention", "name", sender, "gamemode", gamemode, "shown", due, "text", message);
        if (!due) {
            return;
        }

        // Later, as the message itself is not in the chat yet, and the stats belong below it
        Handler.scheduleOnClientThread(() -> command.show(sender), 0L);
    }

    /** Whether the stats of a player were not written a moment ago; from now on they were. */
    boolean isDue(String gamemode, String sender, long now) {
        this.shown.values().removeIf(at -> now - at >= AGAIN_MS);
        return this.shown.putIfAbsent(gamemode + ' ' + sender.toLowerCase(Locale.ROOT), now) == null;
    }
}
