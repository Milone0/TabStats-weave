package tabstats.listener;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.network.play.client.C01PacketChatMessage;
import net.minecraft.network.play.client.C14PacketTabComplete;
import net.weavemc.api.event.PacketEvent;
import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;
import tabstats.TabStats;
import tabstats.command.GameStatsCommand;
import tabstats.config.ModConfig;
import tabstats.config.RequeueSettings;
import tabstats.gui.NameCompletionField;
import tabstats.playerapi.ChatRevealedPlayer;
import tabstats.util.Encounters;
import tabstats.util.FriendList;
import tabstats.util.GameState;
import tabstats.util.Gamemodes;
import tabstats.util.KnownNames;
import tabstats.util.Log;
import tabstats.util.PartyTracker;
import tabstats.util.SessionStats;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * Offers names while the player types in the chat, and goes through them with Tab. Keeps {@link KnownNames}
 * and {@link FriendList} up to date; the chat lines they need come from the {@link ChatListener}.
 */
public class NameCompletionListener {
    private static final int CHECK_EVERY_TICKS = 20;
    /** The server ignores commands sent right after a change of worlds, and {@code /locraw} goes first. */
    private static final long JOIN_GRACE_MS = 5_000L;
    private static final int MAX_PARTY_TRIES = 3;
    /** Commands that take no player, so none is offered there. */
    private static final Set<String> WITHOUT_NAMES = new HashSet<>(Arrays.asList(
            "/play", "/lobby", "/l", "/hub", "/chat", "/lang", "/language"));

    private int ticks;
    private int worldId;
    private long joinedAt;
    private boolean partyAsked;
    private int partyTries;

    private static boolean isOn() {
        return TabStats.isActive() && ModConfig.getInstance().isNameCompletionEnabled();
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (!TabStats.isActive()) {
                // What happens to the party and the friends meanwhile is not seen
                this.partyAsked = false;
                this.partyTries = 0;
                FriendList.get().reset();
                return;
            }
            if (mc.theWorld == null || mc.thePlayer == null) {
                return;
            }

            if (isOn() && mc.currentScreen instanceof GuiChat) {
                NameCompletionField.installIn((GuiChat) mc.currentScreen, NameCompletionListener::namesFor);
            }
            if (++this.ticks % CHECK_EVERY_TICKS == 0) {
                long now = System.currentTimeMillis();
                notePlayers(now);
                ask(mc, now);
            }
        } catch (RuntimeException ex) {
            Log.warn("Could not follow the names to complete", ex);
        }
    }

    /**
     * The chat asks the server for names when Tab is pressed. The mod's own are all there are, so it need not.
     * An exception from here would end the connection.
     */
    @SubscribeEvent
    public void onPacketSend(PacketEvent.Send event) {
        if (!(event.getPacket() instanceof C14PacketTabComplete) || event.isCancelled()) {
            return;
        }
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.isCallingFromMinecraftThread() && mc.currentScreen instanceof GuiChat
                    && NameCompletionField.of((GuiChat) mc.currentScreen) != null) {
                event.setCancelled(true);
            }
        } catch (RuntimeException ex) {
            Log.warn("Could not complete a name", ex);
        }
    }

    /** What fits the last word of a text, the likeliest first: words of the mod's own commands, then names. */
    private static List<String> namesFor(String text) {
        List<String> fitting = new ArrayList<>();
        if (!isOn() || WITHOUT_NAMES.contains(text.split(" ", 2)[0].toLowerCase(Locale.ROOT))) {
            return fitting;
        }
        String typed = text.substring(NameCompletionField.wordStart(text));
        fitting.addAll(GameStatsCommand.suggestionsFor(text));
        fitting.removeIf(word -> word.length() <= typed.length());

        List<String> lobby = new ArrayList<>();
        if (Gamemodes.inSupportedGame()) {
            for (ChatRevealedPlayer player : TabStats.getTabStats().getStatWorld().getChatRevealedPlayers()) {
                if (player.getName() != null) {
                    lobby.add(player.getName());
                }
            }
        }
        fitting.addAll(KnownNames.get().complete(typed, lobby, FriendList.get().getNames(), SessionStats::isSelf,
                System.currentTimeMillis()));
        return fitting;
    }

    /** Notes who is in the game. Not in its lobby, where the tab lists made-up names. */
    private static void notePlayers(long now) {
        GameState game = GameState.get();
        boolean inGame = game.getPhase() == GameState.Phase.RUNNING || game.getPhase() == GameState.Phase.OVER;
        if (!inGame || now - game.getStartedAt() < Encounters.SETTLE_MS || !Gamemodes.inSupportedGame()) {
            return;
        }
        List<String> players = new ArrayList<>();
        for (NetworkPlayerInfo info : TabStats.getTabStats().getGameOverlayListener().getStatsTab().listedPlayers()) {
            GameProfile profile = info.getGameProfile();
            if (!SessionStats.isSelf(profile)) {
                players.add(profile.getName());
            }
        }
        KnownNames.get().meet(players, game.getStartedAt(), game.sawStart());
    }

    /** Asks for the party once after joining Hypixel, then for the friends, page by page, those for name completion only. */
    private void ask(Minecraft mc, long now) {
        if (GameState.get().getWorldId() != this.worldId) {
            this.worldId = GameState.get().getWorldId();
            this.joinedAt = now;
        }
        FriendList friends = FriendList.get();
        friends.followAccount(SessionStats.account());
        // Auto requeue has to know the party as well, not to leave a lobby because of it
        RequeueSettings requeue = ModConfig.getInstance().getRequeueSettings();
        boolean partyNeeded = isOn() || requeue.isEnabled() && requeue.isPlayers();
        if (!partyNeeded || now - this.joinedAt < JOIN_GRACE_MS) {
            return;
        }

        if (!this.partyAsked) {
            this.partyAsked = true;
            this.partyTries++;
            PartyTracker.request((members, error) -> {
                if (error == null || PartyTracker.NOT_IN_PARTY.equals(error)) {
                    KnownNames.get().setParty(members);
                } else if (this.partyTries < MAX_PARTY_TRIES) {
                    // The answer got lost, as in a change of servers
                    this.partyAsked = false;
                }
            });
            return;
        }
        if (!isOn()) {
            return;
        }

        String command = friends.request(now);
        if (command != null) {
            // Past the ChatEvent.Sent of what the player types, see HypixelLocation#tick
            mc.thePlayer.sendQueue.addToSendQueue(new C01PacketChatMessage(command));
        }
    }
}
