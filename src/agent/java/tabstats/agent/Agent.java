package tabstats.agent;

import java.io.File;
import java.lang.instrument.ClassFileTransformer;
import java.lang.instrument.Instrumentation;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.security.ProtectionDomain;
import java.util.Locale;

/**
 * Waits for the game to load its classes. With the first one the mod is put into the class loader of the game
 * ({@link Lunar}), and the ones with a hook are changed on their way in ({@link MinecraftHooks}).
 */
public final class Agent implements ClassFileTransformer {
    private final Path modJar;
    /** The class loader the mod is in. No other one gets hooks, as they would call classes it does not find. */
    private volatile ClassLoader gameLoader;

    private Agent(Path modJar) {
        this.modJar = modJar;
    }

    /** Called by the {@link Launcher}, possibly by one of an older version: the signature has to stay. */
    public static void start(Instrumentation instrumentation, Path modJar) {
        String version = Lunar.otherVersion();
        if (version != null) {
            AgentLog.info("This is Minecraft " + version + ". TabStats is for 1.8.9 and stays off");
            return;
        }

        File weaveCopy = copyInWeave();
        if (weaveCopy != null) {
            AgentLog.info("Weave loads another TabStats, " + weaveCopy + ". This one stays off, or there would be two."
                    + " Delete that file.");
            return;
        }

        Lunar.prepare();
        instrumentation.addTransformer(new Agent(modJar));
        AgentLog.info("Waiting for the game");
    }

    @Override
    public byte[] transform(ClassLoader loader, String className, Class<?> redefined, ProtectionDomain domain,
                            byte[] classFile) {
        if (loader == null || className == null || redefined != null) {
            return null;
        }

        // The JVM would swallow an exception without a word
        try {
            if (this.gameLoader == null && className.equals(Lunar.FIRST_GAME_CLASS)) {
                Lunar.addToGame(loader, this.modJar);
                this.gameLoader = loader;
                AgentLog.info("TabStats is in the game (" + loader + ")");
            }
            return loader == this.gameLoader ? MinecraftHooks.apply(className, classFile) : null;
        } catch (Throwable ex) {
            AgentLog.write("Could not deal with " + className, ex);
            return null;
        }
    }

    /** TabStats up to 1.7 was a mod for Weave. Null when Weave does not run or has none. */
    private static File copyInWeave() {
        if (ClassLoader.getSystemResource("net/weavemc/loader/impl/bootstrap/AgentKt.class") == null) {
            return null;
        }
        String configured = System.getProperty("weave.mods.directory", "").trim();
        Path mods = configured.isEmpty()
                ? Paths.get(System.getProperty("user.home"), ".weave", "mods") : Paths.get(configured);
        for (Path folder : new Path[]{mods, mods.resolve("1.8.9")}) {
            File[] files = folder.toFile().listFiles();
            if (files == null) {
                continue;
            }
            for (File file : files) {
                String name = file.getName().toLowerCase(Locale.ROOT);
                if (name.startsWith("tabstats") && name.endsWith(".jar")) {
                    return file;
                }
            }
        }
        return null;
    }
}
