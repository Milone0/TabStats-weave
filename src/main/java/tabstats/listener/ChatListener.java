package tabstats.listener;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import net.weavemc.api.event.ChatEvent;
import net.weavemc.api.event.PacketEvent;
import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;
import tabstats.TabStats;
import tabstats.playerapi.WorldLoader;
import tabstats.shout.ChatQueue;
import tabstats.shout.ShoutRequest;
import tabstats.shout.Shouter;
import tabstats.util.ChatArrivals;
import tabstats.util.ChatNameParser;
import tabstats.util.GameState;
import tabstats.util.GameTeams;
import tabstats.util.Gamemodes;
import tabstats.util.HypixelLocation;
import tabstats.util.HypixelServer;
import tabstats.util.LobbyParties;
import tabstats.util.Log;
import tabstats.util.OwnChat;
import tabstats.util.ChatColor;
import tabstats.util.PartyTracker;
import tabstats.util.SessionStats;
import tabstats.util.SummaryBanner;
import tabstats.util.TabList;

import java.util.List;

/**
 * Feeds names written in chat into the stat world, so players that a pre-game lobby keeps hidden
 * show up in the tab list as soon as they say anything.
 */
public class ChatListener {
    /** Without a team of their own, looking for the teams takes a walk through the whole tab list. */
    private static final int CHECK_EVERY_TICKS = 4;

    /** Spots the game summary that ends the waiting phase, telling it apart from other banners. */
    private final SummaryBanner banner = new SummaryBanner();
    /** Held from the start, so that the sessions begin with the game and not with the first chat line. */
    private final List<SessionStats> sessions = SessionStats.all();
    private final ChatArrivals arrivals = new ChatArrivals();
    private int ticks;

    /** Network thread, where an exception would end the connection. */
    @SubscribeEvent
    public void onPacket(PacketEvent.Receive event) {
        if (event.getPacket() instanceof S02PacketChat) {
            this.arrivals.arrived(((S02PacketChat) event.getPacket()).getChatComponent(), System.currentTimeMillis());
        }
    }

    /**
     * An exception thrown from here makes the client drop the chat line, so a bug in TabStats
     * would silence the chat. It is logged instead, and the line goes through.
     */
    @SubscribeEvent
    public void onChatReceived(ChatEvent.Received event) {
        try {
            // Before as well: the first lines of a new world come ahead of its first tick
            followGame();
            handleReceived(event);
            followGame();
            followDeath();
        } catch (RuntimeException ex) {
            Log.warn("Could not read a chat line", ex);
        }
    }

    /**
     * No chat line tells of a disconnect, and the next one may come only days later. Nor is the start
     * banner read while the mod is off: a lobby noted before would seem to go on during the game.
     */
    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        if (!TabStats.isActive() && LobbyParties.get().isWaiting()) {
            LobbyParties.get().reset();
        }

        followGame();
        followTeams(System.currentTimeMillis());
    }

    /** Keeps {@link GameState} up to date, which the listeners after this one read, and the sessions. */
    private void followGame() {
        long now = System.currentTimeMillis();
        World world = Minecraft.getMinecraft().theWorld;
        LobbyParties parties = LobbyParties.get();
        parties.enterWorld(world);
        GameState game = GameState.get();
        int before = game.getWorldId();
        game.enterWorld(world, now);
        if (game.getWorldId() != before) {
            // A new world is a new Hypixel server, so where we are has to be asked again
            HypixelLocation.reset();
        }
        game.observe(TabStats.isActive(), parties.isWaiting(), HypixelLocation.inLobby(), Gamemodes.inSupportedGame(), now);
        for (SessionStats session : this.sessions) {
            session.follow(game, now);
        }
    }

    private void followTeams(long now) {
        Minecraft mc = Minecraft.getMinecraft();
        GameState game = GameState.get();
        if (game.getTeam() == null && ++this.ticks % CHECK_EVERY_TICKS != 0 || mc.theWorld == null || mc.thePlayer == null
                || !TabStats.isActive() || !Gamemodes.isIn(Gamemodes.BEDWARS)) {
            return;
        }

        NetworkPlayerInfo own = GameTeams.ownEntry(mc);
        game.teams(own != null || GameTeams.areShown(mc), GameTeams.teamOf(own), GameTeams.isRespawning(own), now);
    }

    private static void followDeath() {
        SessionStats session = SessionStats.of(Gamemodes.resolveCurrent());
        if (session != null && session.isOut()) {
            GameState.get().died();
        }
    }

    private void handleReceived(ChatEvent.Received event) {
        IChatComponent message = event.getMessage();
        if (message == null) {
            return;
        }
        long arrivedAt = this.arrivals.take(message, System.currentTimeMillis());

        /* A /locraw answer: never shown, unless the player typed the command themselves. */
        if (HypixelLocation.handleChatMessage(message.getUnformattedText())) {
            event.setCancelled(true);
            return;
        }

        /* Same for the answer to the /party list that the stat commands send. */
        if (PartyTracker.handleChatMessage(message.getFormattedText())) {
            event.setCancelled(true);
            return;
        }

        if (!TabStats.isActive()) {
            return;
        }

        /* A line the mod printed itself names nobody in this lobby - "[TabStats] scoreboard: ..." was once a player. */
        if (OwnChat.isOwn(message)) {
            return;
        }

        countForSession(message.getFormattedText());
        GameState.get().offer(Gamemodes.resolveCurrent(), message.getFormattedText(), System.currentTimeMillis());

        TabStats tabStats = TabStats.getTabStats();
        WorldLoader statWorld = tabStats == null ? null : tabStats.getStatWorld();
        if (statWorld == null) {
            return;
        }

        /* Dropping names is never gated - the lobby they belong to is gone either way. */
        if (this.banner.offer(message.getFormattedText())) {
            statWorld.clearChatRevealed();
            LobbyParties.get().reset();
            followBanner();
            return;
        }

        LobbyParties.get().offer(ChatColor.stripColor(message.getUnformattedText()),
                SessionStats::isSelf, arrivedAt);

        ChatNameParser.Reveal reveal = ChatNameParser.parse(message.getFormattedText());
        if (reveal == null) {
            return;
        }

        String name = reveal.getName();

        if (reveal.getKind() == ChatNameParser.Kind.HIDE) {
            statWorld.hideFromChat(name);
            return;
        }

        if (SessionStats.isSelf(name)) {
            return;
        }

        /* The server lists them itself, so there is nothing left to uncover. */
        if (TabList.lists(name)) {
            return;
        }

        /* A lobby chats far more than a game does, and none of it is worth an API call. */
        if (!Gamemodes.inSupportedGame()) {
            return;
        }

        statWorld.revealFromChat(name);
    }

    /** The banner that ends a game is one too. */
    private void followBanner() {
        if (this.banner.wasResult()) {
            GameState.get().over();
            ChatQueue.stop();
        } else if (Gamemodes.resolveCurrent() != null && !HypixelLocation.inLobby()) {
            GameState.get().started(System.currentTimeMillis());
        }
    }

    private void countForSession(String line) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) {
            return;
        }

        long now = System.currentTimeMillis();
        SessionStats.offerNick(line);
        /* Only the gamemode's own lines: Mega Walls has final kills too. */
        SessionStats current = SessionStats.of(Gamemodes.resolveCurrent());
        if (current != null) {
            current.offer(line, mc.thePlayer.getName(), now);
        }
    }

    /** A /locraw the player typed in gets its answer shown, unlike the ones the mod sends. */
    @SubscribeEvent
    public void onChatSent(ChatEvent.Sent event) {
        /*
         * "/shout /bw shout ..." - or /sw, or /duels - reaches the command bus as a /shout, which is not ours - so it is
         * caught here, before the server could shout the literal text.
         */
        ShoutRequest.ToEveryone shout = HypixelServer.isOnHypixel() ? ShoutRequest.fromShoutCommand(event.getMessage()) : null;
        if (shout != null) {
            event.setCancelled(true);
            Shouter.run(shout.gamemode, shout.words, true, false);
            return;
        }

        HypixelLocation.handleSentMessage(event.getMessage());
    }
}
