package tabstats.listener;

import net.minecraft.client.Minecraft;
import net.minecraft.client.audio.PositionedSoundRecord;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.util.BlockPos;
import net.minecraft.util.ResourceLocation;
import net.minecraft.world.World;
import net.minecraft.world.WorldSettings;
import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;
import tabstats.TabStats;
import tabstats.config.ModConfig;
import tabstats.shout.ShoutText;
import tabstats.util.ApproachTracker;
import tabstats.util.ChatColor;
import tabstats.util.Gamemodes;
import tabstats.util.OwnChat;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * Warns when a player of another team comes within {@value #ALERT_DISTANCE} blocks of the
 * player's own bed in Bed Wars, when that is switched on in the menu.
 *
 * <p>Entirely local: the warning is a chat line only the player sees, with a sound played by the
 * client itself. Nothing is sent to the server - the positions read are the ones the client
 * already has for drawing the players around it.
 *
 * <p>The bed is the one nearest to where the player stands when the game starts, which is their
 * own island's spawn. Once that bed is broken there is nothing left to guard, and the warnings
 * stop until the next game. Invisible players are warned about like everyone else; players
 * waiting to respawn, and anyone finally killed, are not.
 */
public class BedAlertListener {
    private static final String GAMEMODE = "BEDWARS";
    private static final double ALERT_DISTANCE = 30.0;
    /** How far a reported player has to go back before coming close again is worth a warning. */
    private static final double REARM_DISTANCE = 36.0;
    /** The bed is looked for this far around the spawn, sideways and up or down. */
    private static final int SEARCH_RADIUS = 20;
    private static final int SEARCH_HEIGHT = 8;
    /** Long enough for the island's chunks to arrive; after that the player may have left it. */
    private static final long SEARCH_FOR_MS = 10_000L;
    private static final int SEARCH_EVERY_TICKS = 20;
    private static final int CHECK_EVERY_TICKS = 4;
    private static final ResourceLocation SOUND = new ResourceLocation("note.pling");

    private final ApproachTracker<UUID> tracker = new ApproachTracker<>(ALERT_DISTANCE, REARM_DISTANCE);
    private World lastWorld;
    private BlockPos bed;
    /** When the game was first seen to have started in this world, 0 before. */
    private long gameSeenAt;
    /** Set once there is nothing more to do in this world: no bed found, or it is gone. */
    private boolean doneThisWorld;
    private int ticks;

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != this.lastWorld) {
            this.lastWorld = mc.theWorld;
            reset();
        }

        if (this.doneThisWorld || mc.thePlayer == null || ++this.ticks % CHECK_EVERY_TICKS != 0) {
            return;
        }

        if (!ModConfig.getInstance().isBedAlertEnabled() || !TabStats.isActive()
                || !Gamemodes.inSupportedGame() || !GAMEMODE.equals(Gamemodes.resolveCurrent())) {
            return;
        }

        /* The pre-game lobby gives nobody a team; the game gives everyone one. */
        String ownTeam = teamOf(mc, mc.thePlayer.getUniqueID());
        if (ownTeam == null) {
            return;
        }

        if (this.bed == null) {
            findBed(mc);
            return;
        }

        if (mc.theWorld.isBlockLoaded(this.bed) && mc.theWorld.getBlockState(this.bed).getBlock() != Blocks.bed) {
            this.doneThisWorld = true;
            return;
        }

        warnAbout(mc, ownTeam);
    }

    private void findBed(Minecraft mc) {
        long now = System.currentTimeMillis();
        if (this.gameSeenAt == 0L) {
            this.gameSeenAt = now;
        }

        if (now - this.gameSeenAt > SEARCH_FOR_MS) {
            this.doneThisWorld = true;
            return;
        }

        if (this.ticks % SEARCH_EVERY_TICKS == 0) {
            this.bed = nearestBed(mc.theWorld, new BlockPos(mc.thePlayer));
        }
    }

    private static BlockPos nearestBed(World world, BlockPos center) {
        BlockPos nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.getAllInBox(center.add(-SEARCH_RADIUS, -SEARCH_HEIGHT, -SEARCH_RADIUS),
                center.add(SEARCH_RADIUS, SEARCH_HEIGHT, SEARCH_RADIUS))) {
            if (world.getBlockState(pos).getBlock() != Blocks.bed) {
                continue;
            }

            double distance = pos.distanceSq(center);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = pos;
            }
        }
        return nearest;
    }

    private void warnAbout(Minecraft mc, String ownTeam) {
        double x = this.bed.getX() + 0.5;
        double y = this.bed.getY() + 0.5;
        double z = this.bed.getZ() + 0.5;

        Map<UUID, Double> distances = new LinkedHashMap<>();
        Map<UUID, EntityPlayer> enemies = new LinkedHashMap<>();
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            UUID id = player.getUniqueID();
            String team = teamOf(mc, id);
            if (team == null || team.equals(ownTeam) || isRespawning(mc, id)) {
                continue;
            }

            distances.put(id, player.getDistance(x, y, z));
            enemies.put(id, player);
        }

        for (UUID id : this.tracker.update(distances)) {
            EntityPlayer enemy = enemies.get(id);
            OwnChat.show(ChatColor.GOLD + "[TabStats] " + ScorePlayerTeam.formatPlayerName(enemy.getTeam(), enemy.getName())
                    + ChatColor.GRAY + " is " + ChatColor.WHITE + Math.round(distances.get(id))
                    + ChatColor.GRAY + " blocks from your bed!");
            mc.getSoundHandler().playSound(PositionedSoundRecord.create(SOUND, 1.0F));
        }
    }

    /** The Bed Wars team a player is listed under in the tab, or null when they have none. */
    private static String teamOf(Minecraft mc, UUID id) {
        NetworkPlayerInfo info = mc.thePlayer.sendQueue.getPlayerInfo(id);
        ScorePlayerTeam team = info == null ? null : info.getPlayerTeam();
        return ShoutText.teamFromPrefix(team == null ? null : team.getColorPrefix());
    }

    /** A player waiting to respawn is a spectator for a few seconds, and keeps their team. */
    private static boolean isRespawning(Minecraft mc, UUID id) {
        NetworkPlayerInfo info = mc.thePlayer.sendQueue.getPlayerInfo(id);
        return info != null && info.getGameType() == WorldSettings.GameType.SPECTATOR;
    }

    private void reset() {
        this.tracker.reset();
        this.bed = null;
        this.gameSeenAt = 0L;
        this.doneThisWorld = false;
    }
}
