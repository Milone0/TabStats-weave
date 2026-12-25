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
 */
public class AutoShoutListener {
    /** Lets the start banner and the first chat of the game go by. */
    private static final long MIN_WAIT_MS = 3_000L;
    private static final long MAX_WAIT_MS = 12_000L;
    private static final long MAX_GAME_MS = 60L * 60L * 1000L;
    /** A snapshot walks the whole tab list, which every tick would be wasted on. */
    private static final int CHECK_EVERY_TICKS = 10;

    private World lastWorld;
    private boolean doneThisWorld;
    private long teamsSeenAt;
    private int ticks;
    /** Whether this world was a pre-game lobby first. */
    private boolean sawLobby;
    /** The server of the last game that was seen to, and when: coming back into it is not a new game. */
    private String lastServer;
    private long lastServerAt;

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != this.lastWorld) {
            this.lastWorld = mc.theWorld;
            this.doneThisWorld = false;
            this.teamsSeenAt = 0L;
            this.sawLobby = false;
        }

        LobbyParties parties = LobbyParties.get();
        parties.enterWorld(mc.theWorld);
        this.sawLobby |= parties.isWaiting();

        if (this.doneThisWorld || mc.thePlayer == null || ++this.ticks % CHECK_EVERY_TICKS != 0) {
            return;
        }

        if (!TabStats.isActive()) {
            // Back on later, the mod could not tell that this game has long begun
            this.doneThisWorld = Gamemodes.BEDWARS.equals(Gamemodes.resolveCurrent()) && GameTeams.ownTeam(mc) != null;
            return;
        }

        TabSnapshot snapshot = Gamemodes.isIn(Gamemodes.BEDWARS) ? TabSnapshot.take(Gamemodes.BEDWARS) : null;
        if (snapshot == null || snapshot.getTeams().size() < 2) {
            this.teamsSeenAt = 0L;
            return;
        }

        long now = System.currentTimeMillis();
        if (this.teamsSeenAt == 0L) {
            this.teamsSeenAt = now;
        }

        long waited = now - this.teamsSeenAt;
        ShoutSettings settings = ModConfig.getInstance().getShoutSettings();
        boolean ready = !settings.isAutoShout() || snapshot.allLoaded() && (!settings.isAutoTaggedOnly() || snapshot.allTagsKnown());
        if (waited < MIN_WAIT_MS || (waited < MAX_WAIT_MS && !ready)) {
            return;
        }

        this.doneThisWorld = true;
        String server = HypixelLocation.server();
        boolean cameBack = isSameGame(server, this.lastServer, now - this.lastServerAt, this.sawLobby);
        this.lastServer = server;
        this.lastServerAt = now;
        // Switched on after this moment, it begins with the next game instead of shouting into this one
        if (cameBack || !settings.isAutoShout()) {
            return;
        }
        if (!settings.isAutoShoutInSolo() && isSolo(HypixelLocation.teamSize(), teamOfEachPlayer(snapshot))) {
            return;
        }
        Shouter.run(Gamemodes.BEDWARS, new String[0], false, true);
    }

    /**
     * Hypixel uses the name of a server again for a later game, so it only counts for as long as a
     * game may last - and not when the player was there before the start, which makes it a new one.
     */
    static boolean isSameGame(String server, String lastServer, long sinceLast, boolean sawLobby) {
        return !sawLobby && server != null && server.equals(lastServer) && sinceLast < MAX_GAME_MS;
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
