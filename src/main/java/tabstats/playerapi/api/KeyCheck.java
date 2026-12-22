package tabstats.playerapi.api;

import tabstats.util.Log;

import java.util.function.Function;

/** What an API made of a key when it was checked. */
public enum KeyCheck {
    VALID,
    INVALID,
    /** No answer that says either way: offline, the API down, or something unexpected. */
    UNREACHABLE;

    /** Asked for when a key is checked. Any player does; this one has been around forever. */
    static final String PROBE_UUID = "069a79f444e94726a5befca90e38aaf5";

    /** Runs a check that always comes to an answer, so nobody waits forever for one that crashed. */
    public static KeyCheck of(Function<String, KeyCheck> checker, String key) {
        try {
            return checker.apply(key);
        } catch (RuntimeException ex) {
            Log.warn("Key check failed", ex);
            return UNREACHABLE;
        }
    }
}
