package tabstats.event;

import net.minecraft.network.Packet;
import net.minecraft.util.IChatComponent;
import org.lwjgl.input.Mouse;
import tabstats.TabStats;
import tabstats.util.Log;

/**
 * Called from inside Minecraft. {@code tabstats.agent.MinecraftHooks} knows these methods by name and
 * parameters only, so the compiler does not notice when the two no longer fit; {@code MinecraftHooksTest} does.
 */
public final class GameHooks {
    private GameHooks() {
    }

    /** Minecraft has started, with its window and settings there. */
    public static void gameStarted() {
        try {
            TabStats.start();
        } catch (RuntimeException | LinkageError ex) {
            Log.error("TabStats could not start", ex);
        }
    }

    public static void tick() {
        EventBus.post(TickEvent.Post.INSTANCE);
    }

    /**
     * At the beginning of {@code while (Mouse.next()) {...}}: goes on to the next thing the mouse did until one is
     * not cancelled.
     *
     * @return whether the game has something to deal with; otherwise the loop ends
     */
    public static boolean mouse() {
        while (isCancelled(new MouseEvent())) {
            if (!Mouse.next()) {
                return false;
            }
        }
        return true;
    }

    /** @return whether the line is to be left out; likewise for those below */
    public static boolean chatReceived(IChatComponent message) {
        return isCancelled(new ChatEvent.Received(message));
    }

    public static boolean chatSent(String message) {
        return isCancelled(new ChatEvent.Sent(message));
    }

    public static boolean packetSent(Packet<?> packet) {
        return isCancelled(new PacketEvent.Send(packet));
    }

    public static boolean packetReceived(Packet<?> packet) {
        return isCancelled(new PacketEvent.Receive(packet));
    }

    private static boolean isCancelled(CancellableEvent event) {
        EventBus.post(event);
        return event.isCancelled();
    }
}
