package tabstats.render;

import net.minecraft.client.network.NetworkPlayerInfo;
import tabstats.playerapi.ChatRevealedPlayer;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.api.stats.Stat;

import java.util.Map;

/** One tab entry with everything {@link StatsTab} needs to know to draw it. Made anew every frame. */
final class TabRow {
    /** Where a row's stats lookup stands: only loading and failed are drawn. */
    enum LookupState {
        DONE,
        LOADING,
        FAILED
    }

    final NetworkPlayerInfo info;
    /** What was loaded for the player; null for a spectator, or while nothing is there yet. */
    final HPlayer hPlayer;
    /** Set for a player known only from chat, whose tab entry the mod made up. */
    final ChatRevealedPlayer chatRow;
    final Map<String, Stat> stats;
    /** What the name column shows, formatting included. */
    final String name;
    /** What the row is grouped by when sorting: its team, with all spectators as one more. */
    final String team;
    /** Whether the player's stats are still loading, or could not be loaded. */
    final LookupState lookup;

    TabRow(NetworkPlayerInfo info, HPlayer hPlayer, ChatRevealedPlayer chatRow, Map<String, Stat> stats, String name,
           String team, LookupState lookup) {
        this.info = info;
        this.hPlayer = hPlayer;
        this.chatRow = chatRow;
        this.stats = stats;
        this.name = name;
        this.team = team;
        this.lookup = lookup;
    }
}
