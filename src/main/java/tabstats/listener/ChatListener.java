package tabstats.listener;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.network.play.server.S45PacketTitle;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.World;
import tabstats.event.ChatEvent;
import tabstats.event.PacketEvent;
import tabstats.event.SubscribeEvent;
import tabstats.event.TickEvent;
import tabstats.TabStats;
import tabstats.playerapi.WorldLoader;
import tabstats.reward.AutoClaim;
import tabstats.shout.ChatQueue;
import tabstats.shout.ShoutRequest;
import tabstats.shout.Shouter;
import tabstats.util.ChatArrivals;
import tabstats.util.ChatNameParser;
import tabstats.util.FriendList;
import tabstats.util.GameState;
import tabstats.util.GameTeams;
import tabstats.util.Gamemodes;
import tabstats.util.HeldLines;
import tabstats.util.HeldNames;
import tabstats.util.HypixelLocation;
import tabstats.util.HypixelServer;
import tabstats.util.KnownNames;
import tabstats.util.LobbyParties;
import tabstats.util.Log;
import tabstats.util.OwnChat;
import tabstats.util.ChatColor;
import tabstats.util.PartyTracker;
import tabstats.recorder.Recorder;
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
    private final HeldLines held = new HeldLines();
    private final HeldNames heldNames = new HeldNames();
    private final MentionStats mentions = new MentionStats();
    private int ticks;

    /** Network thread, where an exception would end the connection. */
    @SubscribeEvent
    public void onPacket(PacketEvent.Receive event) {
        if (event.getPacket() instanceof S02PacketChat) {
            this.arrivals.arrived(((S02PacketChat) event.getPacket()).getChatComponent(), System.currentTimeMillis());
        } else if (event.getPacket() instanceof S45PacketTitle) {
            S45PacketTitle title = (S45PacketTitle) event.getPacket();
            if (title.getType() == S45PacketTitle.Type.TITLE && title.getMessage() != null) {
                String text = title.getMessage().getFormattedText();
                // Chat lines are handed over the same way, so it stays in order with them
                Minecraft.getMinecraft().addScheduledTask(() -> handleTitle(text));
            }
        }
    }

    private void handleTitle(String title) {
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (!TabStats.isActive() || mc.theWorld == null || mc.thePlayer == null || !HypixelServer.isOnHypixel()) {
                return;
            }

            followGame();
            readHeld();
            SessionStats session = SessionStats.of(Gamemodes.resolveCurrent());
            if (session != null) {
                session.offerTitle(title, GameTeams.ownPrefix(mc), System.currentTimeMillis());
            }
        } catch (RuntimeException ex) {
            Log.warn("Could not read a title", ex);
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
        if (TabStats.isActive()) {
            try {
                readHeld();
                revealHeld();
            } catch (RuntimeException ex) {
                Log.warn("Could not read a chat line", ex);
            }
        }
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
            SessionStats.followAccount();
        }
        game.observe(TabStats.isActive(), parties.isWaiting(), HypixelLocation.inLobby(), Gamemodes.inSupportedGame(), now);
        for (SessionStats session : this.sessions) {
            session.follow(game, now);
            if (!TabStats.isActive() || HypixelLocation.inLobby()) {
                session.mayBeOver();
            }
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
        game.teams(own != null || GameTeams.areShown(mc), GameTeams.teamOf(own), now);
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
            Recorder.write("hidden", "by", "locraw");
            event.setCancelled(true);
            return;
        }

        /* Same for the pages of the /friend list. */
        if (HypixelServer.isOnHypixel()
                && FriendList.get().handleChatMessage(ChatColor.stripColor(message.getUnformattedText()), System.currentTimeMillis())) {
            Recorder.write("hidden", "by", "friends");
            event.setCancelled(true);
            return;
        }

        /* Same for the answer to the /party list that the stat commands send. */
        if (PartyTracker.handleChatMessage(message.getFormattedText())) {
            Recorder.write("hidden", "by", "party");
            event.setCancelled(true);
            return;
        }

        /* Also while the mod is off, or a nick reset then would go on being taken for the player's. */
        if (HypixelServer.isOnHypixel()) {
            SessionStats.followNick(message.getFormattedText());
        }

        if (!TabStats.isActive()) {
            return;
        }

        /* A line the mod printed itself names nobody in this lobby - "[TabStats] scoreboard: ..." was once a player. */
        if (OwnChat.isOwn(message)) {
            return;
        }

        AutoClaim.get().offer(ChatColor.stripColor(message.getUnformattedText()), System.currentTimeMillis());
        KnownNames.get().offer(ChatColor.stripColor(message.getUnformattedText()), System.currentTimeMillis());

        this.held.hold(message.getFormattedText(), GameState.get().getWorldId(), System.currentTimeMillis());
        readHeld();

        TabStats tabStats = TabStats.getTabStats();
        WorldLoader statWorld = tabStats == null ? null : tabStats.getStatWorld();
        if (statWorld == null) {
            return;
        }

        /* Dropping names is never gated - the lobby they belong to is gone either way. */
        if (this.banner.offer(message.getFormattedText())) {
            statWorld.clearChatRevealed();
            this.heldNames.clear();
            LobbyParties.get().reset();
            followBanner();
            return;
        }

        LobbyParties.get().offer(ChatColor.stripColor(message.getUnformattedText()),
                message.getFormattedText().contains(ChatColor.OBFUSCATE.toString()), SessionStats::isSelf, arrivedAt);

        ChatNameParser.Reveal reveal = ChatNameParser.parse(message.getFormattedText());
        if (reveal == null) {
            return;
        }

        String name = reveal.getName();

        if (reveal.getKind() == ChatNameParser.Kind.HIDE) {
            statWorld.hideFromChat(name);
            this.heldNames.drop(name);
            return;
        }

        if (SessionStats.isSelf(name)) {
            return;
        }

        this.mentions.offer(name, reveal.getMessage(), System.currentTimeMillis());

        /* The server lists them itself, so there is nothing left to uncover. */
        if (TabList.lists(name)) {
            return;
        }

        /* A lobby chats far more than a game does, and none of it is worth an API call. */
        if (!Gamemodes.inSupportedGame()) {
            if (!HypixelLocation.inLobby()) {
                // Just joined, and not known yet: it may be the pre-game lobby of one
                this.heldNames.hold(name, GameState.get().getWorldId());
                Recorder.write("reveal", "name", name, "is", "held");
            }
            return;
        }

        statWorld.revealFromChat(name);
    }

    /** Reveals who wrote before this was known to be a game, or forgets them when it is none. */
    private void revealHeld() {
        if (HypixelLocation.inLobby()) {
            this.heldNames.clear();
            return;
        }

        TabStats tabStats = TabStats.getTabStats();
        WorldLoader statWorld = tabStats == null ? null : tabStats.getStatWorld();
        if (statWorld == null || !Gamemodes.inSupportedGame()) {
            return;
        }
        for (String name : this.heldNames.take(GameState.get().getWorldId())) {
            // By now the server may list them, or the nick is known to be the player's own
            if (!TabList.lists(name) && !SessionStats.isSelf(name)) {
                statWorld.revealFromChat(name);
            }
        }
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

    /** Reads the lines that came, once the sidebar says of which game they are. */
    private void readHeld() {
        Minecraft mc = Minecraft.getMinecraft();
        /* Only the gamemode's own lines: Mega Walls has final kills too. */
        String gamemode = Gamemodes.resolveCurrent();
        SessionStats current = SessionStats.of(gamemode);
        if (mc.thePlayer == null || current == null) {
            return;
        }

        for (HeldLines.Line line : this.held.take(GameState.get().getWorldId(), System.currentTimeMillis())) {
            current.offer(line.text, mc.thePlayer.getName(), line.at);
            GameState.get().offer(gamemode, line.text, line.at);
            followDeath();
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
        PartyTracker.handleSentMessage(event.getMessage());
        FriendList.get().handleSentMessage(event.getMessage(), System.currentTimeMillis());
    }
}
