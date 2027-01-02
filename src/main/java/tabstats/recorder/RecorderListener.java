package tabstats.recorder;

import com.google.gson.JsonObject;
import com.mojang.authlib.GameProfile;
import net.minecraft.block.Block;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C01PacketChatMessage;
import net.minecraft.network.play.server.S02PacketChat;
import net.minecraft.network.play.server.S22PacketMultiBlockChange;
import net.minecraft.network.play.server.S23PacketBlockChange;
import net.minecraft.network.play.server.S45PacketTitle;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.util.BlockPos;
import tabstats.event.ChatEvent;
import tabstats.event.PacketEvent;
import tabstats.event.SubscribeEvent;
import tabstats.event.TickEvent;
import tabstats.TabStats;
import tabstats.config.ModConfig;
import tabstats.config.PlayerRules;
import tabstats.config.RequeueSettings;
import tabstats.config.StatColumnLayout;
import tabstats.config.TagKind;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.StatWorld;
import tabstats.update.Updater;
import tabstats.util.BedwarsMaps;
import tabstats.util.ChatColor;
import tabstats.util.FriendList;
import tabstats.util.GameState;
import tabstats.util.GameTeams;
import tabstats.util.Gamemodes;
import tabstats.util.HypixelLocation;
import tabstats.util.HypixelServer;
import tabstats.util.KnownNames;
import tabstats.util.LobbyParties;
import tabstats.util.Log;
import tabstats.util.OwnChat;
import tabstats.util.SessionStats;

import java.io.File;
import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * Feeds the {@link Recorder} what the server sent - also what the mod does not look at, such as titles and
 * block changes, to check the mod against - and what the mod made of it. Only reads, and only on Hypixel.
 *
 * <p>Registered ahead of all others, so that a chat line is written before what follows from it. A mistake
 * in here must not touch the game, so everything is caught.
 */
public class RecorderListener {
    private static final int TAB_EVERY_TICKS = 10;
    private static final int POSITIONS_EVERY_TICKS = 20;

    /** Weak, as the world is not to be kept in memory once it is left. */
    private WeakReference<Object> world = new WeakReference<>(null);
    private Map<UUID, String> listed = new HashMap<>();
    private int ticks;
    private boolean failed;
    /** Whether a recording was begun that the player has not ended. */
    private boolean begun;
    /** Whether the player is still to be told that it records. */
    private boolean tellDue;
    /** Whether it goes on from before the player joined this server, maybe from before the game was restarted. */
    private boolean goesOn;
    /** Whether the player is still to be told that it ended by itself. */
    private boolean endedDue;
    /** The game ends. What is stopped for that is to go on after the restart. */
    private volatile boolean closing;

    public RecorderListener() {
        Runtime.getRuntime().addShutdownHook(new Thread(() -> {
            this.closing = true;
            Recorder.stop();
        }, "TabStats recorder end"));
    }

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        guarded(() -> {
            if (this.closing) {
                return;
            }
            this.begun &= ModConfig.getInstance().isRecording();
            if (ModConfig.getInstance().isRecording() != Recorder.isOn()) {
                follow(ModConfig.getInstance());
            }
            if (Recorder.isOn() && Minecraft.getMinecraft().thePlayer == null) {
                // In the menu, where nobody can be told. Never so when Hypixel only moves the player to another lobby
                this.tellDue = true;
                this.goesOn = true;
            }
            if (this.tellDue && tellRecording(this.goesOn)) {
                this.tellDue = false;
                this.goesOn = false;
            }
            if (this.endedDue && OwnChat.tell(ChatColor.RED + "The recording ended: the file is full, or cannot be written.")) {
                this.endedDue = false;
            }
            if (!isRecording()) {
                return;
            }

            Minecraft mc = Minecraft.getMinecraft();
            followWorld(mc);
            this.ticks++;
            if (mc.theWorld == null || mc.thePlayer == null) {
                return;
            }

            GameState game = GameState.get();
            Recorder.changed("game", "", game.describe());
            Recorder.changed("where", "", HypixelLocation.describe());
            ScoreObjective sidebar = mc.theWorld.getScoreboard().getObjectiveInDisplaySlot(1);
            Recorder.changed("sidebar", "", sidebar == null ? null : ChatColor.stripColor(sidebar.getDisplayName()));
            recordState(mc);
            if (this.ticks % TAB_EVERY_TICKS == 0) {
                recordTab(mc);
            }
            if (this.ticks % POSITIONS_EVERY_TICKS == 0 && game.getPhase() == GameState.Phase.RUNNING) {
                recordPositions(mc);
            }
        });
    }

    /** What the mod knows besides the game itself. The screen and the sessions every tick, as they can change for a moment only. */
    private void recordState(Minecraft mc) {
        Recorder.changed("screen", "", mc.currentScreen == null ? null : mc.currentScreen.getClass().getSimpleName());
        for (SessionStats session : SessionStats.all()) {
            Recorder.changed("session", session.getGamemode(), session.describe());
        }
        if (this.ticks % TAB_EVERY_TICKS != 0) {
            return;
        }
        Recorder.changed("settings", "", settings(ModConfig.getInstance()));
        Recorder.changed("nick", "", SessionStats.knownNick());
        Recorder.changed("ownTeam", "", GameState.get().getOwnTeam());
        Recorder.changed("lobby", "", LobbyParties.get().describe());
        Recorder.changed("names", "", KnownNames.get().describe());
        Recorder.changed("friendList", "", FriendList.get().describe());
        Recorder.changed("maps", "", BedwarsMaps.describe());
    }

    private static String settings(ModConfig config) {
        RequeueSettings requeue = config.getRequeueSettings();
        StringBuilder text = new StringBuilder("source ").append(config.getStatsSource())
                .append(", mention ").append(config.isMentionStatsEnabled())
                .append(", completion ").append(config.isNameCompletionEnabled())
                .append(", claim ").append(config.isAutoClaimEnabled()).append(" as ").append(config.getRank())
                .append(", requeue ").append(requeue.isEnabled()).append(", players ").append(requeue.isPlayers())
                .append(", maps ").append(requeue.isMaps()).append(", slow ").append(requeue.isSlowGenerators())
                .append(", blacklist ").append(requeue.getMapBlacklist(Gamemodes.BEDWARS)).append(requeue.getMapBlacklist(Gamemodes.SKYWARS))
                .append(", tagged only ").append(requeue.isTaggedOnly()).append(", all ").append(requeue.isMatchAll())
                .append(", flagged ").append(requeue.isAlwaysShowFlagged()).append(", tags");
        for (TagKind kind : TagKind.values()) {
            text.append(requeue.isAutoTag(kind) ? " " + kind : "");
        }
        for (String gamemode : StatColumnLayout.GAMEMODES) {
            for (String stat : PlayerRules.ruleStats(gamemode)) {
                Double minimum = requeue.getMinimum(gamemode, stat);
                if (minimum != null) {
                    text.append(", ").append(gamemode).append(' ').append(stat).append(' ').append(minimum)
                            .append(requeue.isLacking(stat) ? " (skipped)" : "");
                }
            }
        }
        return text.toString();
    }

    private void follow(ModConfig config) {
        if (!config.isRecording()) {
            this.tellDue = false;
            Recorder.stop();
            return;
        }
        if (this.begun) {
            // It ended by itself, as it got too large or cannot be written: the next one would fill the disk, or fail every tick
            this.begun = false;
            this.tellDue = false;
            config.setRecording(false);
            config.save();
            this.endedDue = true;
            return;
        }
        this.begun = true;
        this.tellDue = true;
        this.goesOn = false;
        this.endedDue = false;
        Recorder.start(new File(config.getFile().getAbsoluteFile().getParentFile(), "recordings"));
        this.world = new WeakReference<>(null);
    }

    /** At the start and whenever a server is joined, so that nobody forgets one that goes on since the last time they played. */
    private static boolean tellRecording(boolean goesOn) {
        return OwnChat.tell(ChatColor.RED + (goesOn ? "Still recording" : "Recording") + ChatColor.GRAY + " what happens on Hypixel, private messages included. "
                + ChatColor.WHITE + "/ts record stop" + ChatColor.GRAY + " ends it, " + ChatColor.WHITE + "/ts note <what>"
                + ChatColor.GRAY + " marks a moment when something is wrong.");
    }

    private static boolean isRecording() {
        return Recorder.isOn() && HypixelServer.isOnHypixel();
    }

    /** Each world begins with everything that is needed to read it on its own. */
    private void followWorld(Minecraft mc) {
        if (mc.theWorld == null || mc.theWorld == this.world.get()) {
            return;
        }
        this.world = new WeakReference<>(mc.theWorld);
        this.listed = new HashMap<>();
        Recorder.forget();
        ModConfig config = ModConfig.getInstance();
        Recorder.write("world", "me", mc.getSession().getUsername(), "version", Updater.currentVersion(),
                "mod", config.isModEnabled(), "bedAlert", config.isBedAlertEnabled(),
                "obsidianAlert", config.isObsidianAlertEnabled(), "autoShout", config.getShoutSettings().isAutoShout(),
                "source", config.getStatsSource());
    }

    @SubscribeEvent
    public void onChatReceived(ChatEvent.Received event) {
        guarded(() -> {
            if (!isRecording() || event.getMessage() == null) {
                return;
            }
            followWorld(Minecraft.getMinecraft());
            Recorder.write(OwnChat.isOwn(event.getMessage()) ? "own" : "chat", "text", event.getMessage().getFormattedText());
        });
    }

    /** Any thread. */
    @SubscribeEvent
    public void onSend(PacketEvent.Send event) {
        guarded(() -> {
            if (isRecording() && event.getPacket() instanceof C01PacketChatMessage) {
                Recorder.write("sent", "text", ((C01PacketChatMessage) event.getPacket()).getMessage());
            }
        });
    }

    /** Network thread. The packet is read on the client thread, just before the game handles it. */
    @SubscribeEvent
    public void onPacket(PacketEvent.Receive event) {
        Packet<?> packet = event.getPacket();
        boolean wanted = packet instanceof S45PacketTitle || packet instanceof S23PacketBlockChange
                || packet instanceof S22PacketMultiBlockChange
                || packet instanceof S02PacketChat && ((S02PacketChat) packet).getType() == 2;
        if (wanted && Recorder.isOn()) {
            Minecraft.getMinecraft().addScheduledTask(() -> guarded(() -> read(packet)));
        }
    }

    private void read(Packet<?> packet) {
        Minecraft mc = Minecraft.getMinecraft();
        if (!isRecording() || mc.theWorld == null) {
            return;
        }

        followWorld(mc);
        if (packet instanceof S45PacketTitle) {
            S45PacketTitle title = (S45PacketTitle) packet;
            if (title.getMessage() != null) {
                Recorder.write("title", "type", title.getType(), "text", title.getMessage().getFormattedText());
            }
        } else if (packet instanceof S02PacketChat) {
            Recorder.changed("hotbar", "", ((S02PacketChat) packet).getChatComponent().getFormattedText());
        } else if (packet instanceof S23PacketBlockChange) {
            S23PacketBlockChange change = (S23PacketBlockChange) packet;
            recordBlock(mc, change.getBlockPosition(), change.getBlockState().getBlock());
        } else if (packet instanceof S22PacketMultiBlockChange) {
            for (S22PacketMultiBlockChange.BlockUpdateData change : ((S22PacketMultiBlockChange) packet).getChangedBlocks()) {
                recordBlock(mc, change.getPos(), change.getBlockState().getBlock());
            }
        }
    }

    private static void recordBlock(Minecraft mc, BlockPos pos, Block after) {
        Block before = mc.theWorld.getBlockState(pos).getBlock();
        if (before != after && (isWatched(before) || isWatched(after))) {
            Recorder.write("block", "pos", text(pos), "from", name(before), "to", name(after));
        }
    }

    private static boolean isWatched(Block block) {
        return block == Blocks.bed || block == Blocks.obsidian;
    }

    private static String name(Block block) {
        return block == Blocks.bed ? "bed" : block == Blocks.obsidian ? "obsidian" : block == Blocks.air ? "air" : "other";
    }

    /** A position the way every line of the recording has it. */
    public static String text(BlockPos pos) {
        return pos.getX() + "," + pos.getY() + "," + pos.getZ();
    }

    /** Who is listed, in which team, and where their stats stand - whatever of it is new. */
    private void recordTab(Minecraft mc) {
        TabStats tabStats = TabStats.getTabStats();
        StatWorld stats = tabStats == null ? null : tabStats.getStatWorld();
        Map<UUID, String> now = new HashMap<>();
        for (NetworkPlayerInfo info : mc.thePlayer.sendQueue.getPlayerInfoMap()) {
            GameProfile profile = info.getGameProfile();
            if (profile == null || profile.getId() == null) {
                continue;
            }

            ScorePlayerTeam team = info.getPlayerTeam();
            String prefix = team == null ? "" : team.getColorPrefix();
            String state = stats == null ? "" : stateOf(stats, profile.getId());
            String entry = profile.getName() + '\n' + prefix + '\n' + info.getGameType() + '\n' + state;
            now.put(profile.getId(), entry);
            if (!entry.equals(this.listed.get(profile.getId()))) {
                Recorder.write("tab", "name", profile.getName(), "uuid", profile.getId().version(), "prefix", prefix,
                        "team", GameTeams.teamOf(info), "mode", info.getGameType(), "stats", state);
            }
        }
        for (Map.Entry<UUID, String> before : this.listed.entrySet()) {
            if (!now.containsKey(before.getKey())) {
                Recorder.write("untab", "name", before.getValue().substring(0, before.getValue().indexOf('\n')));
            }
        }
        this.listed = now;
    }

    private static String stateOf(StatWorld stats, UUID id) {
        HPlayer player = stats.getPlayerByUUID(id);
        if (player == null) {
            return stats.isLoading(id) ? "loading" : "none";
        }
        return player.isNicked() ? "nicked" : player.hasGameData() ? "stats" : "no stats";
    }

    private static void recordPositions(Minecraft mc) {
        JsonObject players = new JsonObject();
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            players.addProperty(player.getName(), String.format(Locale.ROOT, "%.1f,%.1f,%.1f", player.posX, player.posY, player.posZ));
        }
        Recorder.write("positions", "hp", mc.thePlayer.getHealth(), "players", players);
    }

    private void guarded(Runnable work) {
        try {
            work.run();
        } catch (RuntimeException ex) {
            // Once: it would come again every tick
            if (!this.failed) {
                this.failed = true;
                Log.warn("Could not record", ex);
            }
        }
    }
}
