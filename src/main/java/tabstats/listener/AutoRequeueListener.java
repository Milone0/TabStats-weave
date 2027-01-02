package tabstats.listener;

import net.minecraft.client.Minecraft;
import tabstats.event.ChatEvent;
import tabstats.event.SubscribeEvent;
import tabstats.event.TickEvent;
import tabstats.TabStats;
import tabstats.config.ModConfig;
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
import tabstats.recorder.Recorder;
import tabstats.util.SessionStats;

import java.util.List;
import java.util.function.Predicate;

/**
 * Queues for another game while a player to get away from waits in the same pre-game lobby, or its map is
 * blacklisted, see {@link RequeueSettings}. Never in a running game, whose loss would count, nor in any other lobby.
 *
 * <p>The lobby hides who is in it, so only players who wrote something in its chat are known.
 */
public class AutoRequeueListener {
    private static final int CHECK_EVERY_TICKS = 10;
    /**
     * Between two commands, whatever the lobbies, and after joining a lobby, as the player may have queued for it
     * themselves: Hypixel turns down those that come too fast.
     */
    private static final long MIN_GAP_MS = 4_000L;
    /** What Hypixel answers then. */
    private static final String TOO_FAST = "Please don't spam the command!";
    /** So many commands in one lobby, should Hypixel find each of them too fast. */
    private static final int MAX_TRIES = 3;
    /** Still in the same lobby this long after the command, it did not work. */
    private static final long FAILED_AFTER_MS = 4_000L;

    /** A change of worlds this soon after the command was its doing. */
    private static final long MOVE_MS = 10_000L;
    /** Lets the first lines of the new lobby go by, or they would push the reason up. */
    private static final long TELL_AFTER_MS = 1_000L;

    /** So many lobbies left in a row, and it rests: with that much to get away from, there may be nothing else. */
    private static final int MAX_IN_A_ROW = 10;
    private static final long REST_MS = 60_000L;

    private int ticks;
    private int worldId;
    /** Whether a game was seen in this world: whatever a chat line makes of it later, it is no lobby any more. */
    private boolean played;
    /**
     * Whether this lobby was tried to be left. There is only one try, or a command that does not work would be sent
     * again and again. Only one that came too fast is taken back, see {@link #isTooFast}.
     */
    private boolean sent;
    /** Commands sent in this lobby. */
    private int tries;
    private long sentAt;
    /** Lobbies left since the last game, or since a minute went by without leaving any. */
    private int inARow;
    private boolean restTold;
    /** Why the last command was sent, until the new lobby is reached and it is told, or the command turns out not to work. */
    private String reason;
    private long enteredAt;

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        long now = System.currentTimeMillis();
        GameState game = GameState.get();
        if (game.getWorldId() != this.worldId) {
            this.worldId = game.getWorldId();
            this.played = false;
            entered(now);
            if (now - this.sentAt >= MOVE_MS) {
                this.reason = null;
            }
        }
        // Sent from this world: the lobby is still the one the reason was found in
        if (this.reason != null && this.sent && now - this.sentAt >= FAILED_AFTER_MS) {
            Recorder.changed("requeue", "failed", String.valueOf(this.sentAt));
        }
        if (this.reason != null && (this.sent
                ? now - this.sentAt >= FAILED_AFTER_MS && OwnChat.tell(ChatColor.RED + "Auto requeue failed: /requeue did not work.")
                : now - this.enteredAt >= TELL_AFTER_MS && OwnChat.tell(this.reason))) {
            this.reason = null;
        }
        this.played |= game.getPhase() == GameState.Phase.RUNNING || game.getPhase() == GameState.Phase.OVER;
        if (this.played) {
            this.inARow = 0;
            this.restTold = false;
        }

        if (this.played || game.getPhase() != GameState.Phase.LOBBY || ++this.ticks % CHECK_EVERY_TICKS != 0) {
            return;
        }
        try {
            check(now);
        } catch (RuntimeException ex) {
            Log.warn("Could not check the lobby for auto requeue", ex);
        }
    }

    @SubscribeEvent
    public void onChatReceived(ChatEvent.Received event) {
        if (event.getMessage() == null) {
            return;
        }
        String line = ChatColor.stripColor(event.getMessage().getUnformattedText());
        if (!isTooFast(line) && isRefusal(line)) {
            OwnChat.tell(ChatColor.RED + "Auto requeue failed: only the party leader can queue.");
        }
    }

    /**
     * Whether a chat line turns the last command down. Its reason is forgotten then: the lobby may be left for
     * something else right after, as when somebody leaves the party, and that would pass for its doing.
     */
    boolean isRefusal(String line) {
        if (!this.sent || this.reason == null || !KnownNames.isLeaderOnly(line)) {
            return false;
        }
        Recorder.write("requeue", "refused", true);
        this.reason = null;
        return true;
    }

    /**
     * Whether a chat line says that the last command came too fast. It is as if it was never sent then, so that
     * it is tried again after the gap. The last try stays, and is told as failed.
     */
    boolean isTooFast(String line) {
        if (!this.sent || this.reason == null || this.tries >= MAX_TRIES || !line.trim().equals(TOO_FAST)) {
            return false;
        }
        Recorder.write("requeue", "tooFast", true, "tries", this.tries);
        this.sent = false;
        this.inARow--;
        this.reason = null;
        return true;
    }

    /** Notes that another lobby was joined. */
    void entered(long now) {
        this.sent = false;
        this.tries = 0;
        this.enteredAt = now;
    }

    /** Whether Hypixel may still find a command too fast. */
    boolean isTooSoon(long now) {
        return now - Math.max(this.sentAt, this.enteredAt) < MIN_GAP_MS;
    }

    /** Notes that the command goes out, and why. */
    void sending(String why, long now) {
        this.sent = true;
        this.tries++;
        this.inARow++;
        this.sentAt = now;
        this.reason = why;
    }

    String getPendingReason() {
        return this.reason;
    }

    private void check(long now) {
        Minecraft mc = Minecraft.getMinecraft();
        RequeueSettings settings = ModConfig.getInstance().getRequeueSettings();
        if (Recorder.isOn()) {
            Recorder.changed("requeueHeld", "", !settings.isEnabled() ? "off" : mc.currentScreen != null ? "screen"
                    : this.sent ? "sent" : isTooSoon(now) ? "gap" : LobbyParties.get().isStarting(now) ? "starting"
                    : KnownNames.get().isLedByOther(SessionStats::isSelf) ? "not leader" : null);
        }
        // An open screen holds it back, or it would take away what is being typed
        if (!settings.isEnabled() || !TabStats.isActive() || mc.thePlayer == null || mc.currentScreen != null
                || this.sent || isTooSoon(now) || LobbyParties.get().isStarting(now)
                // Hypixel lets only the leader of a party queue
                || KnownNames.get().isLedByOther(SessionStats::isSelf)) {
            return;
        }

        String gamemode = Gamemodes.resolveCurrent();
        if (gamemode == null || !HypixelLocation.inGame()) {
            return;
        }

        String found = findReason(settings, gamemode);
        if (found == null || isResting(now)) {
            return;
        }

        sending(found, now);
        Recorder.write("requeue", "reason", found, "inARow", this.inARow);
        mc.thePlayer.sendChatMessage("/requeue");
    }

    private static String findReason(RequeueSettings settings, String gamemode) {
        String map = HypixelLocation.getMap();
        String why = settings.mapReason(gamemode, map, HypixelLocation.getMode());
        if (Recorder.isOn()) {
            Recorder.changed("map", "", map + ", " + HypixelLocation.getMode() + ": " + why);
        }
        if (why != null) {
            return ChatColor.YELLOW + "RQ because of the map " + ChatColor.WHITE + map + ChatColor.GRAY + ": " + ChatColor.RED + why;
        }

        ShoutPlayer dodged = findDodged(TabSnapshot.revealed(gamemode), gamemode, settings,
                name -> KnownNames.get().isInParty(name) || LobbyParties.get().isOwnParty(name));
        return dodged == null ? null : reasonFor(dodged, gamemode, settings);
    }

    private boolean isResting(long now) {
        if (now - this.sentAt >= REST_MS) {
            this.inARow = 0;
            this.restTold = false;
        }
        if (this.inARow < MAX_IN_A_ROW) {
            return false;
        }
        if (!this.restTold) {
            this.restTold = true;
            Recorder.write("requeue", "rests", true, "inARow", this.inARow);
            OwnChat.tell(ChatColor.YELLOW + "Auto requeue left " + MAX_IN_A_ROW + " lobbies in a row and rests for a minute.");
        }
        return true;
    }

    /** {@code RQ because of Hans: FKDR:12.3 | Sniper (Urchin: queues after me)}, with only what the rules were met by. */
    static String reasonFor(ShoutPlayer player, String gamemode, RequeueSettings settings) {
        String stats = player.describeStats(settings.dodgedStats(gamemode, player.getNumbers()));
        String flag = settings.isFlagCounting() ? player.describeFlag() : "";
        return ChatColor.YELLOW + "RQ because of " + ChatColor.WHITE + player.getName() + ChatColor.GRAY + ": "
                + ChatColor.AQUA + stats
                + (stats.isEmpty() || flag.isEmpty() ? "" : ChatColor.GRAY + " | ")
                + ChatColor.RED + flag;
    }

    /** The first player to get away from, or null. Whoever is still loading is looked at again later. */
    static ShoutPlayer findDodged(List<ShoutPlayer> players, String gamemode, RequeueSettings settings, Predicate<String> inParty) {
        for (ShoutPlayer player : players) {
            if (Recorder.isOn()) {
                Recorder.changed("dodge", player.getName(), !player.isLoaded() ? "loading" : player.isFailed() ? "failed"
                        : (inParty.test(player.getName()) ? "party, " : "")
                        + (settings.isDodged(gamemode, player.getNumbers(), player.isFlagged(), player.getTagKinds()) ? "yes" : "no")
                        + ", met " + settings.dodgedStats(gamemode, player.getNumbers()) + ", tags " + player.getTagKinds()
                        + ", flag " + player.describeFlag() + ", " + new java.util.TreeMap<>(player.getNumbers()));
            }
            if (player.isLoaded() && !player.isFailed() && !inParty.test(player.getName())
                    && settings.isDodged(gamemode, player.getNumbers(), player.isFlagged(), player.getTagKinds())) {
                return player;
            }
        }
        return null;
    }
}
