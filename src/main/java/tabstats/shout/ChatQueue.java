package tabstats.shout;

import net.minecraft.client.Minecraft;
import net.minecraft.world.World;
import tabstats.util.GameTeams;
import tabstats.util.Handler;

import java.util.ArrayList;
import java.util.List;

/**
 * Sends chat messages one after another with a pause in between, so a shout of eight teams does
 * not trip Hypixel's spam protection.
 *
 * <p>A new batch replaces whatever is still waiting. The rest is dropped as soon as the game it is about
 * is over for the player: with a world change, their final death, or the {@link #stop end} of the
 * game. Everything runs on the client thread.
 */
public final class ChatQueue {
    /** Hypixel documents no limit; a second apart has not been a problem for chat mods. */
    private static final long DELAY_MS = 1_000L;

    private static int generation;

    private ChatQueue() {
    }

    static void send(List<String> messages) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || messages == null || messages.isEmpty()) {
            return;
        }

        int batch = ++generation;
        boolean playing = mc.thePlayer != null && GameTeams.ownTeam(mc) != null;
        sendFrom(new ArrayList<>(messages), 0, batch, mc.theWorld, playing);
    }

    /** Drops whatever is still waiting. */
    public static void stop() {
        generation++;
    }

    /** @param playing whether the player had a team when the batch began, which a final death takes away */
    private static void sendFrom(List<String> messages, int index, int batch, World world, boolean playing) {
        Minecraft mc = Minecraft.getMinecraft();
        if (batch != generation || mc.thePlayer == null || mc.theWorld == null || mc.theWorld != world
                || playing && GameTeams.ownTeam(mc) == null) {
            return;
        }

        mc.thePlayer.sendChatMessage(messages.get(index));

        int next = index + 1;
        if (next < messages.size()) {
            Handler.scheduleOnClientThread(() -> sendFrom(messages, next, batch, world, playing), DELAY_MS);
        }
    }
}
