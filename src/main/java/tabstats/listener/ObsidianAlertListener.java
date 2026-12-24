package tabstats.listener;

import net.minecraft.block.state.IBlockState;
import net.minecraft.client.Minecraft;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.init.Blocks;
import net.minecraft.item.Item;
import net.minecraft.item.ItemStack;
import net.minecraft.network.Packet;
import net.minecraft.network.play.server.S01PacketJoinGame;
import net.minecraft.network.play.server.S07PacketRespawn;
import net.minecraft.network.play.server.S21PacketChunkData;
import net.minecraft.network.play.server.S22PacketMultiBlockChange;
import net.minecraft.network.play.server.S23PacketBlockChange;
import net.minecraft.network.play.server.S26PacketMapChunkBulk;
import net.minecraft.util.BlockPos;
import net.minecraft.world.World;
import net.weavemc.api.event.PacketEvent;
import net.weavemc.api.event.SubscribeEvent;
import tabstats.TabStats;
import tabstats.config.ModConfig;
import tabstats.util.ChatColor;
import tabstats.util.GameTeams;
import tabstats.util.Gamemodes;
import tabstats.util.Handler;
import tabstats.util.Log;
import tabstats.util.ObsidianWatch;
import tabstats.util.OwnChat;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

/**
 * Says in the chat when another team places obsidian in Bed Wars, when that is switched on under
 * Game Info. Only the player sees the line, and there is no sound.
 *
 * <p>Nothing tells the client what other teams buy. It does hear of every block placed in the part
 * of the map the server has sent it, so islands further away than that go unnoticed.
 */
public class ObsidianAlertListener {

    private final ObsidianWatch watch = new ObsidianWatch();
    /** Weak, as nothing comes along here to clear it once the world is left. */
    private WeakReference<World> lastWorld = new WeakReference<>(null);

    /** Runs on the network thread, where an exception would end the connection. */
    @SubscribeEvent
    public void onPacket(PacketEvent.Receive event) {
        try {
            List<BlockPos> placed = obsidianIn(event.getPacket());
            if (!placed.isEmpty() && ModConfig.getInstance().isObsidianAlertEnabled()) {
                Handler.onClientThread(() -> handlePlaced(placed));
            }
        } catch (RuntimeException ex) {
            Log.warn("Could not read a block change", ex);
        }
    }

    /** The blocks of a packet that are obsidian and were not known to be. Called for every packet, so the blocks stay up to date. */
    private List<BlockPos> obsidianIn(Packet<?> packet) {
        if (packet instanceof S01PacketJoinGame || packet instanceof S07PacketRespawn) {
            this.watch.forgetBlocks();
            return Collections.emptyList();
        }

        if (packet instanceof S21PacketChunkData) {
            // Also what tells the client to drop a chunk it has left behind
            S21PacketChunkData chunk = (S21PacketChunkData) packet;
            forgetChunk(chunk.getChunkX(), chunk.getChunkZ());
            return Collections.emptyList();
        }
        if (packet instanceof S26PacketMapChunkBulk) {
            S26PacketMapChunkBulk chunks = (S26PacketMapChunkBulk) packet;
            for (int i = 0; i < chunks.getChunkCount(); i++) {
                forgetChunk(chunks.getChunkX(i), chunks.getChunkZ(i));
            }
            return Collections.emptyList();
        }

        List<BlockPos> found = new ArrayList<>();
        if (packet instanceof S23PacketBlockChange) {
            S23PacketBlockChange change = (S23PacketBlockChange) packet;
            if (this.watch.changed(change.getBlockPosition(), isObsidian(change.getBlockState()))) {
                found.add(change.getBlockPosition());
            }
        } else if (packet instanceof S22PacketMultiBlockChange) {
            for (S22PacketMultiBlockChange.BlockUpdateData change : ((S22PacketMultiBlockChange) packet).getChangedBlocks()) {
                if (this.watch.changed(change.getPos(), isObsidian(change.getBlockState()))) {
                    found.add(change.getPos());
                }
            }
        }
        return found;
    }

    private void forgetChunk(int x, int z) {
        this.watch.forgetBlocks(pos -> ((BlockPos) pos).getX() >> 4 == x && ((BlockPos) pos).getZ() >> 4 == z);
    }

    private static boolean isObsidian(IBlockState state) {
        return state != null && state.getBlock() == Blocks.obsidian;
    }

    /**
     * Runs on the client thread, queued ahead of the packet itself: the world still has the blocks as
     * they were, with every chunk that came before.
     */
    private void handlePlaced(List<BlockPos> placed) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.theWorld != this.lastWorld.get()) {
            this.lastWorld = new WeakReference<>(mc.theWorld);
            this.watch.reset();
        }

        if (mc.theWorld == null || mc.thePlayer == null || !TabStats.isActive()
                || !Gamemodes.isIn(Gamemodes.BEDWARS)) {
            return;
        }

        /* The pre-game lobby gives nobody a team; the game gives everyone one. */
        String ownTeam = GameTeams.teamOf(mc, mc.thePlayer.getUniqueID());
        if (ownTeam == null) {
            return;
        }

        for (BlockPos pos : placed) {
            if (isObsidian(mc.theWorld.getBlockState(pos))) {
                // There from before it came into view, and only sent again
                continue;
            }

            String team = this.watch.placed(candidates(mc, pos), ownTeam, System.currentTimeMillis());
            if (team != null) {
                String who = ObsidianWatch.UNKNOWN.equals(team) ? ChatColor.WHITE + "Someone" : GameTeams.colored(team);
                OwnChat.tell(who + ChatColor.GRAY + " placed obbi");
            }
        }
    }

    private static List<ObsidianWatch.Candidate> candidates(Minecraft mc, BlockPos pos) {
        List<ObsidianWatch.Candidate> candidates = new ArrayList<>();
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            UUID id = player.getUniqueID();
            String team = GameTeams.teamOf(mc, id);
            if (team == null || GameTeams.isRespawning(mc, id)) {
                continue;
            }

            ItemStack held = player.getHeldItem();
            boolean obsidian = held != null && held.getItem() == Item.getItemFromBlock(Blocks.obsidian);
            candidates.add(new ObsidianWatch.Candidate(team,
                    player.getDistance(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5), obsidian));
        }
        return candidates;
    }
}
