package tabstats.gui;

import java.util.HashMap;
import java.util.Map;

/**
 * Sources waiting to be turned on until their key is checked. The answer may take a while, and by
 * then the player may have decided otherwise - on another screen, even - so every later decision
 * about a source cancels the one before. Client thread only.
 */
final class PendingSwitches {
    private static final Map<String, Object> PENDING = new HashMap<>();

    private PendingSwitches() {
    }

    /** Waits to turn a source on, in place of any earlier attempt. The token goes to {@link #settle}. */
    static Object begin(String sourceName) {
        Object token = new Object();
        PENDING.put(sourceName, token);
        return token;
    }

    static boolean isPending(String sourceName) {
        return PENDING.containsKey(sourceName);
    }

    static void cancel(String sourceName) {
        PENDING.remove(sourceName);
    }

    /** The check is through. True when the source is still wanted on, so not cancelled or begun anew. */
    static boolean settle(String sourceName, Object token) {
        return token != null && PENDING.remove(sourceName, token);
    }
}
