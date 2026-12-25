package tabstats.listener;

import net.minecraft.client.Minecraft;
import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;
import tabstats.config.ModConfig;
import tabstats.config.ShoutSettings;
import tabstats.shout.ShoutPlayer;
import tabstats.shout.Shouter;
import tabstats.shout.TabSnapshot;
import tabstats.util.GameState;
import tabstats.util.Gamemodes;
import tabstats.util.HypixelLocation;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Runs {@code /bw shout} by itself once per Bed Wars game, when that is switched on in the
 * settings - in Solo only when that is switched on as well, since there is no team chat there.
 *
 * <p>The start of a game is when the tab list shows teams - a pre-game lobby has none. The shout
 * then waits a moment, so it does not land in the middle of the start banner, and for the stats of
 * everyone in the tab; whoever is still loading after {@link #MAX_WAIT_MS} is left out.
 *
 * <p>Only when the player was there at the start, see {@link GameState#sawStart}: not after coming back into
 * a running game, nor when the mod or the setting is switched on in the middle of one.
 */
public class AutoShoutListener {
    /** Lets the start banner and the first chat of the game go by. */
    private static final long MIN_WAIT_MS = 3_000L;
    private static final long MAX_WAIT_MS = 12_000L;
    /** A snapshot walks the whole tab list, which every tick would be wasted on. */
    private static final int CHECK_EVERY_TICKS = 10;

    private int worldId;
    private boolean doneThisWorld;
    private int ticks;

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        GameState game = GameState.get();
        if (game.getWorldId() != this.worldId) {
            this.worldId = game.getWorldId();
            this.doneThisWorld = false;
        }

        if (this.doneThisWorld || mc.thePlayer == null || ++this.ticks % CHECK_EVERY_TICKS != 0
                || game.getPhase() != GameState.Phase.RUNNING || game.getTeamsSince() == 0L) {
            return;
        }

        if (!game.sawStart()) {
            this.doneThisWorld = true;
            return;
        }

        TabSnapshot snapshot = Gamemodes.isIn(Gamemodes.BEDWARS) ? TabSnapshot.take(Gamemodes.BEDWARS) : null;
        if (snapshot == null || snapshot.getTeams().size() < 2) {
            return;
        }

        long waited = System.currentTimeMillis() - game.getTeamsSince();
        ShoutSettings settings = ModConfig.getInstance().getShoutSettings();
        boolean ready = !settings.isAutoShout() || snapshot.allLoaded() && (!settings.isAutoTaggedOnly() || snapshot.allTagsKnown());
        if (waited < MIN_WAIT_MS || (waited < MAX_WAIT_MS && !ready)) {
            return;
        }

        this.doneThisWorld = true;
        // Switched on after this moment, it begins with the next game instead of shouting into this one
        if (!settings.isAutoShout()) {
            return;
        }
        if (!settings.isAutoShoutInSolo() && isSolo(HypixelLocation.teamSize(), teamOfEachPlayer(snapshot))) {
            return;
        }
        Shouter.run(Gamemodes.BEDWARS, new String[0], false, true);
    }

    private static List<String> teamOfEachPlayer(TabSnapshot snapshot) {
        List<String> teams = new ArrayList<>();
        for (ShoutPlayer player : snapshot.getPlayers()) {
            teams.add(player.getTeam());
        }
        return teams;
    }

    /**
     * @param teamSize         the mode's team size, 0 when Hypixel did not say
     * @param teamOfEachPlayer decides it then: nobody shares a team in Solo
     */
    static boolean isSolo(int teamSize, List<String> teamOfEachPlayer) {
        if (teamSize > 0) {
            return teamSize == 1;
        }

        Set<String> seen = new HashSet<>();
        for (String team : teamOfEachPlayer) {
            if (team != null && !seen.add(team)) {
                return false;
            }
        }
        return true;
    }
}
