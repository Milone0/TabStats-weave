package tabstats.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.world.WorldSettings;
import tabstats.shout.ShoutText;

import java.util.UUID;

/** Who plays for which Bed Wars team, as the tab list has it. Client thread only, in a world. */
public final class GameTeams {
    private GameTeams() {
    }

    /** The Bed Wars team a player is listed under in the tab, or null when they have none. */
    public static String teamOf(Minecraft mc, UUID id) {
        NetworkPlayerInfo info = mc.thePlayer.sendQueue.getPlayerInfo(id);
        ScorePlayerTeam team = info == null ? null : info.getPlayerTeam();
        return ShoutText.teamFromPrefix(team == null ? null : team.getColorPrefix());
    }

    /** A player waiting to respawn is a spectator for a few seconds, and keeps their team. */
    public static boolean isRespawning(Minecraft mc, UUID id) {
        NetworkPlayerInfo info = mc.thePlayer.sendQueue.getPlayerInfo(id);
        return info != null && info.getGameType() == WorldSettings.GameType.SPECTATOR;
    }
}
