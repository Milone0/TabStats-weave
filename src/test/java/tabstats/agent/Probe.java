package tabstats.agent;

import io.netty.channel.ChannelHandlerContext;
import net.minecraft.client.gui.GuiNewChat;
import net.minecraft.network.EnumPacketDirection;
import net.minecraft.network.NetworkManager;
import net.minecraft.network.Packet;
import net.minecraft.network.play.client.C01PacketChatMessage;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;
import tabstats.event.ChatEvent;
import tabstats.event.EventBus;
import tabstats.event.PacketEvent;
import tabstats.event.SubscribeEvent;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Queue;

/** Runs inside the game {@link FakeLunar} loads, and sees the mod and the changed classes as the game does. */
public final class Probe {
    private static boolean cancel;

    private final List<String> seen = new ArrayList<>();

    @SubscribeEvent
    public void onSend(PacketEvent.Send event) {
        this.seen.add("send");
        event.setCancelled(cancel);
    }

    @SubscribeEvent
    public void onReceive(PacketEvent.Receive event) {
        this.seen.add("receive");
        event.setCancelled(cancel);
    }

    @SubscribeEvent
    public void onChat(ChatEvent.Received event) {
        this.seen.add(event.getMessage().getUnformattedText());
        event.setCancelled(cancel);
    }

    public static void run() throws Exception {
        // Java checks the changed code of a class when it is initialized
        for (String name : new String[]{"client.Minecraft", "client.gui.GuiNewChat", "client.entity.EntityPlayerSP",
                "network.NetworkManager"}) {
            Class.forName("net.minecraft." + name, true, Probe.class.getClassLoader());
        }

        Probe probe = new Probe();
        EventBus.subscribe(probe);

        NetworkManager network = new NetworkManager(EnumPacketDirection.CLIENTBOUND);
        Packet<?> packet = new C01PacketChatMessage("hello");
        cancel = true;
        network.sendPacket(packet);
        network.sendPacket(packet, null);
        check(waiting(network) == 0, "a cancelled packet was sent");
        cancel = false;
        network.sendPacket(packet);
        network.sendPacket(packet, null);
        check(waiting(network) == 2, "a packet was not sent");

        Method read = NetworkManager.class.getDeclaredMethod("channelRead0", ChannelHandlerContext.class, Packet.class);
        read.setAccessible(true);
        cancel = true;
        // Without a channel, going on would be a NullPointerException
        read.invoke(network, null, packet);

        GuiNewChat chat = new GuiNewChat(null);
        IChatComponent line = new ChatComponentText("a line");
        chat.printChatMessageWithOptionalDeletion(line, 0);

        check(probe.seen.equals(Arrays.asList("send", "send", "send", "send", "receive", "a line")), probe.seen.toString());
    }

    private static int waiting(NetworkManager network) throws Exception {
        Field queue = NetworkManager.class.getDeclaredField("outboundPacketsQueue");
        queue.setAccessible(true);
        return ((Queue<?>) queue.get(network)).size();
    }

    private static void check(boolean ok, String otherwise) {
        if (!ok) {
            throw new AssertionError(otherwise);
        }
    }
}
