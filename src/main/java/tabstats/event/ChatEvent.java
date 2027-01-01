package tabstats.event;

import net.minecraft.util.IChatComponent;

public final class ChatEvent {
    private ChatEvent() {
    }

    /** A line is about to be shown in the chat, whoever wrote it. */
    public static final class Received extends CancellableEvent {
        private final IChatComponent message;

        public Received(IChatComponent message) {
            this.message = message;
        }

        public IChatComponent getMessage() {
            return this.message;
        }
    }

    /** The player, or the mod for them, is about to send a message or a command. */
    public static final class Sent extends CancellableEvent {
        private final String message;

        public Sent(String message) {
            this.message = message;
        }

        public String getMessage() {
            return this.message;
        }
    }
}
