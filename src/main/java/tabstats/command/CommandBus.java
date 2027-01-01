package tabstats.command;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.network.play.client.C14PacketTabComplete;
import net.minecraft.network.play.server.S3APacketTabComplete;
import tabstats.event.ChatEvent;
import tabstats.event.PacketEvent;
import tabstats.event.SubscribeEvent;
import tabstats.util.Handler;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;
import java.util.TreeSet;
import java.util.concurrent.CopyOnWriteArrayList;

/** Catches the mod's commands on their way to the server, and adds them to what Tab offers in the chat. */
public final class CommandBus {
    private final List<Command> commands = new CopyOnWriteArrayList<>();
    /** What the mod has for the text the server was asked about last. */
    private volatile List<String> pending;

    public void register(Command... commands) {
        this.commands.addAll(Arrays.asList(commands));
    }

    @SubscribeEvent
    public void onChatSent(ChatEvent.Sent event) {
        if (event.isCancelled() || event.getMessage() == null) {
            return;
        }
        String message = event.getMessage().trim();
        if (!message.startsWith("/")) {
            return;
        }

        String[] words = message.substring(1).split("\\s+");
        for (Command command : this.commands) {
            if (command.matches(words[0])) {
                // First, so that it does not go to the server even when the command fails
                event.setCancelled(true);
                command.execute(words);
                return;
            }
        }
    }

    /** The server is asked on Tab. What the mod knows is kept until the answer is there. */
    @SubscribeEvent
    public void onPacketSend(PacketEvent.Send event) {
        if (event.getPacket() instanceof C14PacketTabComplete && !event.isCancelled()) {
            this.pending = suggestionsFor((C14PacketTabComplete) event.getPacket());
        }
    }

    @SubscribeEvent
    public void onPacketReceive(PacketEvent.Receive event) {
        if (!(event.getPacket() instanceof S3APacketTabComplete) || event.isCancelled()) {
            return;
        }
        List<String> own = this.pending;
        this.pending = null;
        if (own == null || own.isEmpty()) {
            return;
        }

        // The packet cannot be changed, so the chat gets the answer from here instead
        event.setCancelled(true);
        String[] all = merge(own, ((S3APacketTabComplete) event.getPacket()).func_149630_c());
        Handler.onClientThread(() -> {
            GuiScreen screen = Minecraft.getMinecraft().currentScreen;
            if (screen instanceof GuiChat) {
                ((GuiChat) screen).onAutocompleteResponse(all);
            }
        });
    }

    List<String> suggestionsFor(C14PacketTabComplete packet) {
        String text = packet.getMessage();
        List<String> suggestions = new ArrayList<>();
        if (!text.startsWith("/")) {
            return suggestions;
        }

        // -1 keeps the empty word behind a space, which is the one to complete then
        String[] words = text.substring(1).split("\\s+", -1);
        for (Command command : this.commands) {
            if (words.length == 1) {
                for (String name : command.getNames()) {
                    if (command.matches(name) && name.startsWith(words[0].toLowerCase(Locale.ROOT))) {
                        suggestions.add("/" + name);
                    }
                }
            } else if (command.matches(words[0])) {
                String[] own = command.getSuggestions(Arrays.copyOfRange(words, 1, words.length), packet.getTargetBlock());
                return own == null ? suggestions : Arrays.asList(own);
            }
        }
        return suggestions;
    }

    static String[] merge(List<String> own, String[] fromServer) {
        TreeSet<String> all = new TreeSet<>(own);
        all.addAll(Arrays.asList(fromServer));
        return all.toArray(new String[0]);
    }
}
