package tabstats.listener;

import net.minecraft.client.Minecraft;
import net.minecraft.world.World;
import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;
import tabstats.TabStats;
import tabstats.config.ModConfig;
import tabstats.config.ShoutSettings;
import tabstats.shout.ShoutPlayer;
import tabstats.shout.Shouter;
import tabstats.shout.TabSnapshot;
import tabstats.util.GameStart;
import tabstats.util.GameTeams;
import tabstats.util.Gamemodes;
import tabstats.util.HypixelLocation;
import tabstats.util.LobbyParties;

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
 * <p>Only when the player was there at the start, see {@link GameStart}: not after coming back into
 * a running game, nor when the mod or the setting is switched on in the middle of one.
 */
public class AutoShoutListener {
    /** Lets the start banner and the first chat of the game go by. */
    private static final long MIN_WAIT_MS = 3_000L;
    private static final long MAX_WAIT_MS = 12_000L;
    /** A snapshot walks the whole tab list, which every tick would be wasted on. */
    private static final int CHECK_EVERY_TICKS = 10;

    private World lastWorld;
    private boolean doneThisWorld;
    private long teamsSeenAt;
    private int ticks;
    private final GameStart start = new GameStart();

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        long now = System.currentTimeMillis();
        boolean newWorld = mc.theWorld != this.lastWorld;
        if (newWorld) {
            this.lastWorld = mc.theWorld;
            this.doneThisWorld = false;
            this.teamsSeenAt = 0L;
        }

        LobbyParties parties = LobbyParties.get();
        parties.enterWorld(mc.theWorld);
        boolean active = TabStats.isActive();
        // Switched off in a lobby, the mod does not see it end
        this.start.tick(active && parties.isWaiting(), newWorld || !active, now);

        if (this.doneThisWorld || mc.thePlayer == null || ++this.ticks % CHECK_EVERY_TICKS != 0) {
            return;
        }

        if (!active) {
            // Back on later, the mod could not tell that this game has long begun
            this.doneThisWorld = Gamemodes.BEDWARS.equals(Gamemodes.resolveCurrent()) && GameTeams.ownTeam(mc) != null;
            return;
        }

        TabSnapshot snapshot = Gamemodes.isIn(Gamemodes.BEDWARS) ? TabSnapshot.take(Gamemodes.BEDWARS) : null;
        if (snapshot == null || snapshot.getTeams().size() < 2) {
            this.teamsSeenAt = 0L;
            return;
        }

        if (this.teamsSeenAt == 0L) {
            if (!this.start.isStarting(now)) {
                this.doneThisWorld = true;
                return;
            }
            this.teamsSeenAt = now;
        }

        long waited = now - this.teamsSeenAt;
        ShoutSettings settings = ModConfig.getInstance().getShoutSettings();
        boolean ready = !settings.isAutoShout() || snapshot.allLoaded() && (!settings.isAutoTaggedOnly() || snapshot.allTagsKnown());
        if (waited < MIN_WAIT_MS || (waited < MAX_WAIT_MS && !ready)) {
            return;
        }

        this.doneThisWorld = true;
        this.start.done();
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
