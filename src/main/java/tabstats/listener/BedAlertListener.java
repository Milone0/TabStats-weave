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
import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;
import tabstats.TabStats;
import tabstats.config.ModConfig;
import tabstats.util.ApproachTracker;
import tabstats.util.BedWatch;
import tabstats.util.ChatColor;
import tabstats.util.GameTeams;
import tabstats.util.Gamemodes;
import tabstats.util.OwnChat;
import tabstats.util.RespawnWatch;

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
 * own island's spawn. Coming back into a running game they may still be waiting to respawn, so it is
 * looked for again when they do. Once that bed is broken there is nothing left to guard, and the warnings
 * stop until the next game. Invisible players are warned about like everyone else; players
 * waiting to respawn, and anyone finally killed, are not.
 */
public class BedAlertListener {
    private static final double ALERT_DISTANCE = 30.0;
    /** How far a reported player has to go back before coming close again is worth a warning. */
    private static final double REARM_DISTANCE = 36.0;
    /** The bed is looked for this far around the spawn, sideways and up or down. */
    private static final int SEARCH_RADIUS = 20;
    private static final int SEARCH_HEIGHT = 8;
    private static final int CHECK_EVERY_TICKS = 4;
    private static final ResourceLocation SOUND = new ResourceLocation("note.pling");

    private final ApproachTracker<UUID> tracker = new ApproachTracker<>(ALERT_DISTANCE, REARM_DISTANCE);
    private final BedWatch<BlockPos> bedWatch = new BedWatch<>();
    /** Watches the player alone, by their team. */
    private final RespawnWatch<String> respawns = new RespawnWatch<>();
    private World lastWorld;
    private int ticks;

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != this.lastWorld) {
            this.lastWorld = mc.theWorld;
            this.tracker.reset();
            this.bedWatch.reset();
            this.respawns.reset();
        }

        if (mc.thePlayer == null || ++this.ticks % CHECK_EVERY_TICKS != 0) {
            return;
        }

        boolean modOn = ModConfig.getInstance().isModEnabled();
        if (modOn && (!TabStats.isActive() || !Gamemodes.isIn(Gamemodes.BEDWARS))) {
            return;
        }

        /* The pre-game lobby gives nobody a team; the game gives everyone one. */
        NetworkPlayerInfo own = GameTeams.ownEntry(mc);
        String ownTeam = GameTeams.teamOf(own);
        if (ownTeam == null) {
            return;
        }

        if (!modOn) {
            this.bedWatch.missed();
            return;
        }

        long now = System.currentTimeMillis();
        boolean respawning = GameTeams.isRespawning(own);
        this.respawns.update(ownTeam, respawning, now);
        if (!this.respawns.atSpawn(now).isEmpty()) {
            this.respawns.done(ownTeam);
            this.bedWatch.respawned();
        }

        // Also while the alert is off, or switching it on later would find somebody else's bed
        BlockPos bed = this.bedWatch.update(now,
                () -> respawning ? null : nearestBed(mc.theWorld, new BlockPos(mc.thePlayer)), pos -> isBroken(mc.theWorld, pos));
        if (bed == null || !ModConfig.getInstance().isBedAlertEnabled()) {
            this.tracker.reset();
            return;
        }

        warnAbout(mc, ownTeam, bed);
    }

    private static boolean isBroken(World world, BlockPos bed) {
        // Without the "false" the client calls every chunk loaded, and one out of range reads as air
        return world.isBlockLoaded(bed, false) && world.getBlockState(bed).getBlock() != Blocks.bed;
    }

    private static BlockPos nearestBed(World world, BlockPos center) {
        BlockPos nearest = null;
        double nearestDistance = Double.MAX_VALUE;
        // One position moved along, as this looks at some 28,000 blocks
        for (BlockPos pos : BlockPos.getAllInBoxMutable(center.add(-SEARCH_RADIUS, -SEARCH_HEIGHT, -SEARCH_RADIUS),
                center.add(SEARCH_RADIUS, SEARCH_HEIGHT, SEARCH_RADIUS))) {
            if (world.getBlockState(pos).getBlock() != Blocks.bed) {
                continue;
            }

            double distance = pos.distanceSq(center);
            if (distance < nearestDistance) {
                nearestDistance = distance;
                nearest = new BlockPos(pos);
            }
        }
        return nearest;
    }

    private void warnAbout(Minecraft mc, String ownTeam, BlockPos bed) {
        double x = bed.getX() + 0.5;
        double y = bed.getY() + 0.5;
        double z = bed.getZ() + 0.5;

        Map<UUID, Double> distances = new LinkedHashMap<>();
        Map<UUID, EntityPlayer> enemies = new LinkedHashMap<>();
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            UUID id = player.getUniqueID();
            String team = GameTeams.teamOf(mc, id);
            if (team == null || team.equals(ownTeam) || GameTeams.isRespawning(mc.thePlayer.sendQueue.getPlayerInfo(id))) {
                continue;
            }

            distances.put(id, player.getDistance(x, y, z));
            enemies.put(id, player);
        }

        for (UUID id : this.tracker.update(distances)) {
            EntityPlayer enemy = enemies.get(id);
            OwnChat.tell(ScorePlayerTeam.formatPlayerName(enemy.getTeam(), enemy.getName())
                    + ChatColor.GRAY + " is " + ChatColor.WHITE + Math.round(distances.get(id))
                    + ChatColor.GRAY + " blocks from your bed!");
            mc.getSoundHandler().playSound(PositionedSoundRecord.create(SOUND, 1.0F));
        }
    }
}
