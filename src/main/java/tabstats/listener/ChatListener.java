package tabstats.listener;

import net.minecraft.client.Minecraft;
import net.minecraft.util.IChatComponent;
import net.weavemc.api.event.ChatEvent;
import net.weavemc.api.event.SubscribeEvent;
import tabstats.TabStats;
import tabstats.playerapi.WorldLoader;
import tabstats.shout.ShoutRequest;
import tabstats.shout.Shouter;
import tabstats.util.ChatNameParser;
import tabstats.util.Encounters;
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

/**
 * Feeds names written in chat into the stat world, so players that a pre-game lobby keeps hidden
 * show up in the tab list as soon as they say anything.
 */
public class ChatListener {
    /** Spots the game summary that ends the waiting phase, telling it apart from other banners. */
    private final SummaryBanner banner = new SummaryBanner();
    /** Held from the start, so that the session begins with the game and not with the first chat line. */
    private final SessionStats session = SessionStats.get();

    /**
     * An exception thrown from here makes the client drop the chat line, so a bug in TabStats
     * would silence the chat. It is logged instead, and the line goes through.
     */
    @SubscribeEvent
    public void onChatReceived(ChatEvent.Received event) {
        try {
            handleReceived(event);
        } catch (RuntimeException ex) {
            Log.warn("Could not read a chat line", ex);
        }
    }

    private void handleReceived(ChatEvent.Received event) {
        IChatComponent message = event.getMessage();
        if (message == null) {
            return;
        }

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

        TabStats tabStats = TabStats.getTabStats();
        WorldLoader statWorld = tabStats == null ? null : tabStats.getStatWorld();
        if (statWorld == null) {
            return;
        }

        /* Dropping names is never gated - the lobby they belong to is gone either way. */
        if (this.banner.offer(message.getFormattedText())) {
            statWorld.clearChatRevealed();
            LobbyParties.get().reset();
            noteGameStart();
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        LobbyParties.get().enterWorld(mc.theWorld);
        LobbyParties.get().offer(ChatColor.stripColor(message.getUnformattedText()),
                this::isSelf, System.currentTimeMillis());

        ChatNameParser.Reveal reveal = ChatNameParser.parse(message.getFormattedText());
        if (reveal == null) {
            return;
        }

        String name = reveal.getName();

        if (reveal.getKind() == ChatNameParser.Kind.HIDE) {
            statWorld.hideFromChat(name);
            return;
        }

        if (isSelf(name)) {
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

    /** The banner that ends a game is one too, but coming back into a game must not count it again. */
    private void noteGameStart() {
        if (this.banner.wasResult() || Gamemodes.resolveCurrent() == null) {
            return;
        }

        long now = System.currentTimeMillis();
        Encounters.get().enterWorld(Minecraft.getMinecraft().theWorld, now);
        Encounters.get().gameStarted(now);
    }

    private void countForSession(String line) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) {
            return;
        }

        long now = System.currentTimeMillis();
        this.session.enterWorld(mc.theWorld, now);
        this.session.offerNick(line);
        /* Mega Walls has final kills too. */
        if (Gamemodes.BEDWARS.equals(Gamemodes.resolveCurrent())) {
            this.session.offer(line, mc.thePlayer.getName(), now);
        }
    }

    /** A /locraw the player typed in gets its answer shown, unlike the ones the mod sends. */
    @SubscribeEvent
    public void onChatSent(ChatEvent.Sent event) {
        /*
         * "/shout /bw shout ..." reaches the command bus as a /shout, which is not ours - so it is
         * caught here, before the server could shout the literal text.
         */
        String[] shoutWords = HypixelServer.isOnHypixel() ? ShoutRequest.fromShoutCommand(event.getMessage()) : null;
        if (shoutWords != null) {
            event.setCancelled(true);
            Shouter.run(Gamemodes.BEDWARS, shoutWords, true, false);
            return;
        }

        HypixelLocation.handleSentMessage(event.getMessage());
    }

    /** The nick counts as well: that is what the server calls a nicked player in the chat. */
    private boolean isSelf(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        return mc.thePlayer != null && this.session.isOwn(name, mc.thePlayer.getName());
    }
}
