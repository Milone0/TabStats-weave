package tabstats.gui;

import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The keys a source accepted a moment ago. A source is turned on only with a checked key; one
 * checked on its settings screen is not checked again when it is turned on right after. Only for a
 * short while, though: a key can stop working - Hypixel then switches back to Bordic by itself -
 * and turning the source on again later must not trust the old answer.
 */
final class VerifiedKeys {
    private static final long TRUST_MS = 2L * 60L * 1000L;
    private static final Map<String, Accepted> ACCEPTED = new ConcurrentHashMap<>();

    private static final class Accepted {
        private final String key;
        private final long at;

        private Accepted(String key, long at) {
            this.key = key;
            this.at = at;
        }
    }

    private VerifiedKeys() {
    }

    static void accept(String sourceId, String key) {
        ACCEPTED.put(sourceId, new Accepted(key.trim(), System.currentTimeMillis()));
    }

    static void reject(String sourceId) {
        ACCEPTED.remove(sourceId);
    }

    static boolean isAccepted(String sourceId, String key) {
        Accepted accepted = ACCEPTED.get(sourceId);
        return key != null && accepted != null && accepted.key.equals(key.trim())
                && System.currentTimeMillis() - accepted.at < TRUST_MS;
    }
}
