package tabstats.util;

import org.apache.logging.log4j.LogManager;
import org.apache.logging.log4j.Logger;
import tabstats.recorder.Recorder;

/**
 * The mod's logger. Minecraft 1.8.9 ships log4j, so this writes to the game log next to
 * everything else - which is the only place a failure on a worker thread can show up at all.
 */
public final class Log {
    private static final Logger LOGGER = LogManager.getLogger("TabStats");

    private Log() {
    }

    public static void info(String message) {
        LOGGER.info(message);
        record(() -> Recorder.write("info", "text", message));
    }

    public static void warn(String message) {
        LOGGER.warn(message);
        record(() -> Recorder.problem(message, null));
    }

    public static void warn(String message, Throwable cause) {
        LOGGER.warn(message, cause);
        record(() -> Recorder.problem(message, cause));
    }

    public static void error(String message, Throwable cause) {
        LOGGER.error(message, cause);
        record(() -> Recorder.problem(message, cause));
    }

    /** The recorder needs Gson. Without it, the mod must still be able to log why it does not start. */
    private static void record(Runnable line) {
        try {
            line.run();
        } catch (LinkageError ignored) {
            // It is in the game log
        }
    }
}
