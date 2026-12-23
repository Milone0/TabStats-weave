package tabstats.util;

import net.minecraft.client.Minecraft;
import net.minecraft.util.ChatComponentText;
import net.minecraft.util.IChatComponent;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * Chat lines the mod prints for the player. They reach the chat listener like any server line, and
 * one shaped like {@code [TabStats] scoreboard: BEDWARS} was read as a player called "Scoreboard"
 * and looked up again and again - so every line the mod prints goes through here, and the listener
 * leaves them alone. Call on the client thread.
 *
 * <p>Lines are compared by identity only. Never hash or compare a chat component by value: 1.8.9's
 * {@code ChatStyle.hashCode()} throws on the null fields most server lines have, and an exception
 * in the chat listener makes the client drop the line.
 */
public final class OwnChat {
    /** More than any one command prints at once; the listener sees a line right after it is printed. */
    private static final int REMEMBERED = 64;
    private static final String PREFIX = ChatColor.GOLD + "[TabStats] ";
    private static final Deque<IChatComponent> PRINTED = new ArrayDeque<>();
    /** Set while a line is being handed to the chat, for a listener that is called right then. */
    private static boolean printing;

    private OwnChat() {
    }

    /**
     * Shows a line marked as coming from TabStats. The text brings its own colour.
     *
     * @return false when there is no player to show it to
     */
    public static boolean tell(String text) {
        return show(PREFIX + text);
    }

    /**
     * Shows a line in the player's chat, if there is a player.
     *
     * @return false when there is none
     */
    public static boolean show(String text) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null || text == null) {
            return false;
        }

        IChatComponent line = new ChatComponentText(text);
        synchronized (PRINTED) {
            PRINTED.addFirst(line);
            if (PRINTED.size() > REMEMBERED) {
                PRINTED.removeLast();
            }
        }

        printing = true;
        try {
            mc.thePlayer.addChatMessage(line);
        } finally {
            printing = false;
        }
        return true;
    }

    /** Whether the line is one the mod printed itself, rather than one from the server. */
    public static boolean isOwn(IChatComponent line) {
        if (printing) {
            return true;
        }

        if (line == null) {
            return false;
        }

        synchronized (PRINTED) {
            for (IChatComponent printed : PRINTED) {
                if (printed == line) {
                    return true;
                }
            }
        }
        return false;
    }
}
