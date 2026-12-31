package tabstats.listener;

import net.minecraft.client.Minecraft;
import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;
import tabstats.TabStats;
import tabstats.config.ModConfig;
import tabstats.config.PlayerRules;
import tabstats.config.RequeueSettings;
import tabstats.shout.ShoutPlayer;
import tabstats.shout.TabSnapshot;
import tabstats.util.ChatColor;
import tabstats.util.GameState;
import tabstats.util.Gamemodes;
import tabstats.util.HypixelLocation;
import tabstats.util.KnownNames;
import tabstats.util.LobbyParties;
import tabstats.util.Log;
import tabstats.util.OwnChat;

import java.util.List;
import java.util.function.Predicate;

/**
 * Queues for another game while a player to get away from waits in the same pre-game lobby, see
 * {@link RequeueSettings}. Never in a running game, whose loss would count, nor in any other lobby.
 *
 * <p>The lobby hides who is in it, so only players who wrote something in its chat are known.
 */
public class AutoRequeueListener {
    private static final int CHECK_EVERY_TICKS = 10;
    /** Between two commands, whatever the lobbies: Hypixel turns down those that come too fast. */
    private static final long MIN_GAP_MS = 4_000L;
    /** Once more, in another way, should the first not work. After that it is no use, as for a party member who is not its leader. */
    private static final int MAX_TRIES = 2;

    /** A change of worlds this soon after the command was its doing. */
    private static final long MOVE_MS = 10_000L;
    /** Lets the first lines of the new lobby go by, or they would push the reason up. */
    private static final long TELL_AFTER_MS = 1_000L;

    private int ticks;
    private int worldId;
    /** Whether a game was seen in this world: whatever a chat line makes of it later, it is no lobby any more. */
    private boolean played;
    private int tries;
    private long sentAt;
    /** Why the last command was sent, until the new lobby is reached and it is told. */
    private String reason;
    private long enteredAt;

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        long now = System.currentTimeMillis();
        GameState game = GameState.get();
        if (game.getWorldId() != this.worldId) {
            this.worldId = game.getWorldId();
            this.played = false;
            this.tries = 0;
            this.enteredAt = now;
            if (now - this.sentAt >= MOVE_MS) {
                this.reason = null;
            }
        }
        // No tries yet: this is not the lobby the reason was found in
        if (this.reason != null && this.tries == 0 && now - this.enteredAt >= TELL_AFTER_MS && OwnChat.tell(this.reason)) {
            this.reason = null;
        }
        this.played |= game.getPhase() == GameState.Phase.RUNNING || game.getPhase() == GameState.Phase.OVER;

        if (this.played || game.getPhase() != GameState.Phase.LOBBY || ++this.ticks % CHECK_EVERY_TICKS != 0) {
            return;
        }
        try {
            check(now);
        } catch (RuntimeException ex) {
            Log.warn("Could not check the lobby for auto requeue", ex);
        }
    }

    private void check(long now) {
        Minecraft mc = Minecraft.getMinecraft();
        RequeueSettings settings = ModConfig.getInstance().getRequeueSettings();
        // An open screen holds it back, or it would take away what is being typed
        if (!settings.isEnabled() || !TabStats.isActive() || mc.thePlayer == null || mc.currentScreen != null
                || this.tries >= MAX_TRIES || now - this.sentAt < MIN_GAP_MS || LobbyParties.get().isStarting(now)) {
            return;
        }

        String gamemode = Gamemodes.resolveCurrent();
        if (gamemode == null || !HypixelLocation.inGame()) {
            return;
        }

        ShoutPlayer dodged = findDodged(TabSnapshot.revealed(gamemode), gamemode, settings,
                name -> KnownNames.get().isInParty(name) || LobbyParties.get().isOwnParty(name));
        if (dodged == null) {
            return;
        }

        String command = HypixelLocation.queueCommand(this.tries > 0);
        this.tries++;
        this.sentAt = now;
        this.reason = reasonFor(dodged, gamemode);
        mc.thePlayer.sendChatMessage(command);
    }

    /** {@code RQ because of Hans: STAR:512 FKDR:12.3 | Sniper (Urchin: queues after me)}, with the stats a rule can be about. */
    static String reasonFor(ShoutPlayer player, String gamemode) {
        String stats = player.describeStats(PlayerRules.ruleStats(gamemode));
        String flag = player.describeFlag();
        return ChatColor.YELLOW + "RQ because of " + ChatColor.WHITE + player.getName() + ChatColor.GRAY + ": "
                + ChatColor.AQUA + stats
                + (stats.isEmpty() || flag.isEmpty() ? "" : ChatColor.GRAY + " | ")
                + ChatColor.RED + flag;
    }

    /** The first player to get away from, or null. Whoever is still loading is looked at again later. */
    static ShoutPlayer findDodged(List<ShoutPlayer> players, String gamemode, RequeueSettings settings, Predicate<String> inParty) {
        for (ShoutPlayer player : players) {
            if (player.isLoaded() && !player.isFailed() && !inParty.test(player.getName())
                    && settings.isDodged(gamemode, player.getNumbers(), player.isFlagged(), player.getTagKinds())) {
                return player;
            }
        }
        return null;
    }
}
