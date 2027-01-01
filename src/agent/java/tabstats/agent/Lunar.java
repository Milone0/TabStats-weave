package tabstats.agent;

import java.net.URL;
import java.nio.file.Path;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** What TabStats has to know about Lunar Client itself. Checked against Lunar 1.8.9 in January 2027. */
final class Lunar {
    /**
     * The game begins with this class, and the loader that asks for it is the one all of Minecraft
     * comes from. Lunar keeps the names of Minecraft readable in 1.8.9 (the MCP ones).
     */
    static final String FIRST_GAME_CLASS = "net/minecraft/client/main/Main";

    /** The class the hooks call. It is looked up once to see that the game finds the mod. */
    private static final String MOD_CLASS = "tabstats.event.GameHooks";

    private Lunar() {
    }

    /**
     * The version in the arguments of the game when it is not the one TabStats is made for, as when the agent is set for
     * all versions in Lunar. Null when it is, or when it cannot be told.
     */
    static String otherVersion() {
        Matcher version = Pattern.compile("--version[ =](\\d+\\.\\d+)\\S*")
                .matcher(System.getProperty("sun.java.command", ""));
        return version.find() && !version.group(1).equals("1.8") ? version.group(1) : null;
    }

    /** Before any class of Lunar is loaded. */
    static void prepare() {
        // Lunar keeps classes it has changed once, and would take them from there past the hooks
        System.setProperty("ichor.prebakeClasses", "false");
    }

    /**
     * Lunar's GenesisClassLoader is a URLClassLoader that makes {@code addURL} public. It looks into its own
     * jars before it asks its parent, so the mod finds Minecraft and Minecraft finds the mod.
     *
     * @throws ReflectiveOperationException when the loader is no longer like that; no hook may be set then,
     *                                      as the game would crash at the first one
     */
    static void addToGame(ClassLoader loader, Path modJar) throws Exception {
        loader.getClass().getMethod("addURL", URL.class).invoke(loader, modJar.toUri().toURL());
        ClassLoader actual = Class.forName(MOD_CLASS, false, loader).getClassLoader();
        if (actual != loader) {
            throw new ClassNotFoundException(MOD_CLASS + " comes from " + actual + ", not from " + loader);
        }
    }
}
