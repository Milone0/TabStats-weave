package tabstats.listener;

import net.minecraft.block.BlockBed;
import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.util.BlockPos;
import net.minecraft.util.Vec3;
import net.minecraft.world.World;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.storage.ExtendedBlockStorage;
import tabstats.event.ChatEvent;
import tabstats.event.SubscribeEvent;
import tabstats.event.TickEvent;
import tabstats.config.ModConfig;
import tabstats.util.BedOwners;
import tabstats.util.ChatColor;
import tabstats.util.GameState;
import tabstats.util.GameTeams;
import tabstats.util.Log;
import tabstats.util.ObsidianWatch;
import tabstats.util.OwnChat;
import tabstats.recorder.Recorder;
import tabstats.recorder.RecorderListener;
import tabstats.util.RespawnWatch;
import tabstats.util.SessionStats;
import tabstats.util.TeamBeds;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/**
 * Says in the chat when the bed of another team has obsidian around it in Bed Wars, when that is
 * switched on under Game Info. Only the player sees the line, and there is no sound.
 *
 * <p>It looks at the client's own copy of the map rather than waiting for the server to announce a
 * block, so obsidian placed while its chunk was not loaded is found as soon as it is. Beds and their
 * teams are noted also while the alert is off, so that it can be switched on at any time.
 */
public class ObsidianAlertListener {
    private static final int CHECK_EVERY_TICKS = 5;
    /** Obsidian counts this far around the bed, sideways and up. */
    private static final int OBSIDIAN_RADIUS = 4;
    /** A spawn is this close to its bed, sideways and up or down. */
    private static final double SPAWN_RADIUS = 25.0;
    private static final double SPAWN_HEIGHT = 12.0;

    /** Beds are looked for in the chunks this far around, a few new ones per tick. */
    private static final int SCAN_RADIUS = 12;
    private static final int CHUNKS_PER_TICK = 4;

    /** Lets everyone be moved to their island. */
    private static final long START_SETTLE_MS = 1_000L;
    /** Lets the map arrive before the beds in it are looked for. */
    private static final long START_SCAN_MS = 6_000L;
    /** Nobody can afford obsidian until then. */
    private static final long START_OVER_MS = 30_000L;

    /** By then a bed that the chat says is destroyed is gone from the world too. */
    private static final long BED_GONE_MS = 1_000L;

    /** Where a player was as the game started. With the team, as the player may leave before it is needed. */
    private static final class Start {
        private final String team;
        private final Vec3 position;

        private Start(String team, Vec3 position) {
            this.team = team;
            this.position = position;
        }
    }

    private final ObsidianWatch<BlockPos> watch = new ObsidianWatch<>();
    private final BedOwners<BlockPos> owners = new BedOwners<>();
    private final RespawnWatch<UUID> respawns = new RespawnWatch<>();
    /** Everyone who was seen in a team. */
    private final Set<UUID> players = new HashSet<>();
    /** Every bed on the map as far as it was seen, decoration too. */
    private final Set<BlockPos> found = new HashSet<>();
    /** Those of them that are a team's. */
    private List<BlockPos> beds = Collections.emptyList();
    private final Set<Long> scannedChunks = new HashSet<>();
    /** Everyone in sight, again and again and in that order, until the beds are found that belong to them. */
    private final List<Start> starts = new ArrayList<>();

    /** When the chat last told of a destroyed bed. */
    private long bedDestroyedAt;
    private int worldId;
    /** Whether the last look for beds ended before every loaded chunk was looked through. */
    private boolean moreToScan;
    private int ticks;

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        GameState game = GameState.get();
        if (game.getWorldId() != this.worldId) {
            this.worldId = game.getWorldId();
            reset();
        }

        // Only Bed Wars has teams, and none are known while the mod is off
        String ownTeam = game.getTeam();
        if (mc.theWorld == null || mc.thePlayer == null) {
            return;
        }

        long now = System.currentTimeMillis();
        if (ownTeam == null) {
            if (game.getTeamsSince() != 0L && !game.isOut()) {
                // Back in a running game, the player waits for a respawn that tells which bed is theirs
                this.respawns.update(mc.thePlayer.getUniqueID(), true, now);
            }
            return;
        }

        long playedFor = now - game.getTeamsSince();
        boolean checkNow = ++this.ticks % CHECK_EVERY_TICKS == 0;
        boolean starting = game.sawStart() && playedFor < START_SCAN_MS;
        if (!starting && (checkNow || this.moreToScan)) {
            this.moreToScan = scanForBeds(mc);
        }
        if (!checkNow) {
            return;
        }

        watchPlayers(mc, now, starting && playedFor >= START_SETTLE_MS);
        // With some beds still to be found, the nearest one may be the neighbours'
        if (!this.moreToScan && !this.scannedChunks.isEmpty()) {
            learnOwners(mc, now);
        }
        // The chat is ahead of the block: the bed just destroyed would pass for that of the only team left
        boolean byExclusion = game.sawStart() && now - this.bedDestroyedAt >= BED_GONE_MS;
        checkBeds(mc, ownTeam, game.sawStart(), byExclusion, playedFor < START_OVER_MS);
    }

    /** An exception thrown from here makes the client drop the chat line. */
    @SubscribeEvent
    public void onChatReceived(ChatEvent.Received event) {
        try {
            if (event.getMessage() == null || GameState.get().getTeamsSince() == 0L) {
                return;
            }

            String team = GameTeams.ofDestroyedBed(event.getMessage().getUnformattedText(), GameState.get().getTeam());
            if (team != null) {
                this.owners.bedDestroyed(team);
                this.bedDestroyedAt = System.currentTimeMillis();
            }
        } catch (RuntimeException ex) {
            Log.warn("Could not read a chat line", ex);
        }
    }

    private void reset() {
        this.watch.reset();
        this.owners.reset();
        this.respawns.reset();
        this.players.clear();
        this.found.clear();
        this.beds = Collections.emptyList();
        this.scannedChunks.clear();
        this.starts.clear();
        this.moreToScan = false;
    }

    /**
     * Looks through the loaded chunks that were not looked through yet, the nearest first.
     *
     * @return whether some may be left
     */
    private boolean scanForBeds(Minecraft mc) {
        int centerX = mc.thePlayer.chunkCoordX;
        int centerZ = mc.thePlayer.chunkCoordZ;
        int left = CHUNKS_PER_TICK;
        for (int ring = 0; ring <= SCAN_RADIUS; ring++) {
            for (int dx = -ring; dx <= ring; dx++) {
                // Only the edge of the square: the inside was the rings before
                int step = Math.abs(dx) == ring ? 1 : 2 * ring;
                for (int dz = -ring; dz <= ring; dz += step) {
                    if (scan(mc.theWorld, centerX + dx, centerZ + dz) && --left == 0) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    /** @return whether there was anything to look through, void not counting */
    private boolean scan(World world, int chunkX, int chunkZ) {
        long key = (long) chunkX << 32 | chunkZ & 0xFFFFFFFFL;
        if (this.scannedChunks.contains(key) || !isLoaded(world, new BlockPos(chunkX << 4, 0, chunkZ << 4))) {
            return false;
        }

        this.scannedChunks.add(key);
        Chunk chunk = world.getChunkFromChunkCoords(chunkX, chunkZ);
        boolean anything = false;
        boolean foundAny = false;
        for (ExtendedBlockStorage section : chunk.getBlockStorageArray()) {
            if (section == null) {
                continue;
            }

            anything = true;
            for (int i = 0; i < 4096; i++) {
                int x = i & 15;
                int y = i >> 8;
                int z = i >> 4 & 15;
                if (isBed(section.get(x, y, z))) {
                    this.found.add(new BlockPos((chunkX << 4) + x, section.getYLocation() + y, (chunkZ << 4) + z));
                    foundAny = true;
                }
            }
        }
        if (foundAny) {
            this.beds = TeamBeds.among(this.found);
        }
        return anything;
    }

    /** Only the head, so that a bed counts once. */
    private static boolean isBed(IBlockState state) {
        return state.getBlock() == Blocks.bed && state.getValue(BlockBed.PART) == BlockBed.EnumPartType.HEAD;
    }

    private static boolean isLoaded(World world, BlockPos pos) {
        // Without the "false" the client calls every chunk loaded, and one out of range reads as air
        return world.isBlockLoaded(pos, false);
    }

    /** Notes which teams play, who dies and respawns, and at the start where everyone is. */
    private void watchPlayers(Minecraft mc, long now, boolean starting) {
        Set<UUID> alive = new HashSet<>();
        for (NetworkPlayerInfo info : mc.thePlayer.sendQueue.getPlayerInfoMap()) {
            // Whoever is dead has no team, whether they come back or not
            String team = GameTeams.teamOf(info);
            if (team == null) {
                continue;
            }

            UUID id = info.getGameProfile().getId();
            alive.add(id);
            this.owners.plays(team);
            this.respawns.update(id, false, now);

            Vec3 position = starting ? positionOf(mc, info) : null;
            if (position != null) {
                this.starts.add(new Start(team, position));
            }
        }

        // The dead may be missing from the tab list altogether
        for (UUID id : this.players) {
            if (!alive.contains(id)) {
                this.respawns.update(id, true, now);
            }
        }
        this.players.addAll(alive);
    }

    /** Notes who spawned at which bed. */
    private void learnOwners(Minecraft mc, long now) {
        // A team's first position near a bed decides: before may be the lobby, after that they walk away
        for (Start start : this.starts) {
            BlockPos bed = bedAt(start.position);
            if (bed != null) {
                this.owners.startedAt(bed, start.team);
            }
        }
        this.starts.clear();

        for (UUID id : this.respawns.atSpawn(now)) {
            NetworkPlayerInfo info = mc.thePlayer.sendQueue.getPlayerInfo(id);
            String team = GameTeams.teamOf(info);
            Vec3 position = team == null ? null : positionOf(mc, info);
            BlockPos bed = position == null ? null : bedAt(position);
            if (bed != null) {
                this.owners.respawnedAt(bed, team);
                this.respawns.done(id);
            }
        }
    }

    /** Null when the player is out of sight. */
    private static Vec3 positionOf(Minecraft mc, NetworkPlayerInfo info) {
        // The player's own entity may have another UUID than the tab entry while they are nicked
        EntityPlayer player = SessionStats.isSelf(info.getGameProfile()) ? mc.thePlayer
                : mc.theWorld.getPlayerEntityByUUID(info.getGameProfile().getId());
        return player == null ? null : player.getPositionVector();
    }

    /** The bed of the island a position is on, or null when none is known there. */
    private BlockPos bedAt(Vec3 position) {
        BlockPos nearest = null;
        double nearestDistance = SPAWN_RADIUS * SPAWN_RADIUS;
        for (BlockPos bed : this.beds) {
            double dx = bed.getX() + 0.5 - position.xCoord;
            double dz = bed.getZ() + 0.5 - position.zCoord;
            double distance = dx * dx + dz * dz;
            if (distance <= nearestDistance && Math.abs(bed.getY() - position.yCoord) <= SPAWN_HEIGHT) {
                nearestDistance = distance;
                nearest = bed;
            }
        }
        return nearest;
    }

    /**
     * @param sawStart whether the player was there at the start, rather than coming back into a running game
     * @param byExclusion whether the last unknown bed may go to the last team without one
     * @param early    whether nobody can have placed obsidian yet, had they been there since the start
     */
    private void checkBeds(Minecraft mc, String ownTeam, boolean sawStart, boolean byExclusion, boolean early) {
        boolean alertOn = ModConfig.getInstance().isObsidianAlertEnabled();
        for (BlockPos bed : this.beds) {
            if (!isLoaded(mc.theWorld, bed) || !isBed(mc.theWorld.getBlockState(bed))) {
                continue;
            }

            lookAround(mc.theWorld, bed, sawStart && early);
            String owner = this.owners.ownerOf(bed, byExclusion);
            if (Recorder.isOn()) {
                Recorder.changed("bed", RecorderListener.text(bed), owner);
            }
            if (!alertOn) {
                continue;
            }

            if (owner == null && !sawStart && this.owners.isBedSought(ownTeam)) {
                // Back in a running game, this may be the player's own bed until they respawned at theirs
                continue;
            }

            String team = this.watch.report(bed, owner, ownTeam);
            if (team != null) {
                String who = ObsidianWatch.UNKNOWN.equals(team) ? ChatColor.WHITE + "Someone" : GameTeams.colored(team);
                OwnChat.tell(who + ChatColor.GRAY + " has obbi");
            }
        }
    }

    private void lookAround(World world, BlockPos bed, boolean gameStarting) {
        // One position moved along, as this looks at some 500 blocks per bed
        for (BlockPos pos : BlockPos.getAllInBoxMutable(bed.add(-OBSIDIAN_RADIUS, -1, -OBSIDIAN_RADIUS),
                bed.add(OBSIDIAN_RADIUS, OBSIDIAN_RADIUS, OBSIDIAN_RADIUS))) {
            // The area may reach into a chunk that is not loaded
            if (isLoaded(world, pos)) {
                boolean obsidian = world.getBlockState(pos).getBlock() == Blocks.obsidian;
                // Kept only if it is obsidian, and what is kept must not move along
                this.watch.saw(bed, obsidian ? new BlockPos(pos) : pos, obsidian, gameStarting);
            }
        }
    }
}
