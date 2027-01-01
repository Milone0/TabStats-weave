package tabstats.agent;

import java.io.ByteArrayOutputStream;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.InvocationTargetException;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.Arrays;
import java.util.jar.JarFile;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;

/**
 * What {@code -javaagent} starts. It picks the newest TabStats, unpacks it and hands over to {@link Agent}.
 *
 * <p>Windows keeps the jar named in the argument locked while the game runs, so {@code /ts update} puts
 * the new one next to it, as {@code <jar>.update}. This class is the only one that always comes from the old jar.
 * <b>It cannot be fixed by an update, so keep it small and do not change what both sides rely on:</b> the two
 * {@code inner} jars, {@code Implementation-Version}, {@code Agent.start(Instrumentation, Path)} and the
 * property {@link #JAR_PROPERTY}.
 *
 * <p>Whatever goes wrong here, the game starts, if need be without TabStats.
 */
public final class Launcher {
    /** Tells the mod which jar was started, as {@code /ts update} writes next to it. */
    static final String JAR_PROPERTY = "tabstats.jar";
    private static final String UPDATE_SUFFIX = ".update";
    private static final long KEEP_UNPACKED_MILLIS = 7L * 24L * 60L * 60L * 1000L;

    private Launcher() {
    }

    public static void premain(String arguments, Instrumentation instrumentation) {
        if (System.getProperty(JAR_PROPERTY) != null) {
            log("TabStats is in Lunar's JVM arguments twice, only the first one is used", null);
            return;
        }
        try {
            Path home = Paths.get(System.getProperty("user.home"), ".tabstats");
            Files.createDirectories(home);
            // No matter if that fails, the new lines go below the old ones then
            home.resolve("agent.log").toFile().delete();

            Path own = Paths.get(Launcher.class.getProtectionDomain().getCodeSource().getLocation().toURI());
            System.setProperty(JAR_PROPERTY, own.toString());
            Path update = own.resolveSibling(own.getFileName() + UPDATE_SUFFIX);
            if (!startUpdate(own, update, home, instrumentation)) {
                start(own, home, instrumentation);
            }
        } catch (Throwable ex) {
            log("TabStats could not start", ex);
        }
    }

    /** @return whether the update runs; otherwise it is the turn of the jar that was started */
    private static boolean startUpdate(Path own, Path update, Path home, Instrumentation instrumentation) {
        if (!Files.isRegularFile(update)) {
            return false;
        }
        try {
            if (compareVersions(versionOf(update), versionOf(own)) <= 0) {
                Files.deleteIfExists(update);
                return false;
            }
            start(update, home, instrumentation);
            return true;
        } catch (Throwable ex) {
            log("The update " + update + " does not start, using " + own, ex);
            return false;
        }
    }

    private static void start(Path jar, Path home, Instrumentation instrumentation) throws Throwable {
        Path agent;
        Path mod;
        // Closed again before anything runs, so that the next update can replace it
        try (JarFile file = new JarFile(jar.toFile())) {
            log("Launcher starts TabStats " + versionOf(file) + " from " + jar, null);
            Path cache = Files.createDirectories(home.resolve("cache"));
            agent = unpack(file, "agent", cache);
            mod = unpack(file, "mod", cache);
            deleteOld(cache, agent, mod);
        }

        // Not under the loader of the game's launcher: that has an ASM of its own, maybe an older one
        ClassLoader parent = ClassLoader.getSystemClassLoader().getParent();
        URLClassLoader loader = new URLClassLoader(new URL[]{agent.toUri().toURL()}, parent);
        try {
            loader.loadClass("tabstats.agent.Agent").getMethod("start", Instrumentation.class, Path.class)
                    .invoke(null, instrumentation, mod);
        } catch (InvocationTargetException ex) {
            throw ex.getCause();
        }
    }

    /** Named after its content, so another running game can go on using the version it started with. */
    private static Path unpack(JarFile jar, String name, Path cache) throws IOException, NoSuchAlgorithmException {
        ZipEntry entry = jar.getEntry("inner/" + name + ".jar");
        if (entry == null) {
            throw new IOException(jar.getName() + " has no inner/" + name + ".jar");
        }

        byte[] content = read(jar.getInputStream(entry));
        StringBuilder hash = new StringBuilder();
        for (byte b : Arrays.copyOf(MessageDigest.getInstance("SHA-256").digest(content), 8)) {
            hash.append(String.format("%02x", b & 0xFF));
        }

        Path target = cache.resolve(name + "-" + hash + ".jar");
        if (holds(target, content)) {
            // Only for deleteOld, so it does not matter if it fails
            target.toFile().setLastModified(System.currentTimeMillis());
            return target;
        }

        Path part = Files.createTempFile(cache, name, ".part");
        try {
            Files.write(part, content);
            Files.move(part, target, StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException ex) {
            // Another game that started at the same moment was faster and has it open already
            if (!holds(target, content)) {
                throw ex;
            }
        } finally {
            Files.deleteIfExists(part);
        }
        return target;
    }

    private static boolean holds(Path file, byte[] content) throws IOException {
        return Files.isRegularFile(file) && Arrays.equals(Files.readAllBytes(file), content);
    }

    private static void deleteOld(Path cache, Path... used) {
        File[] files = cache.toFile().listFiles();
        if (files == null) {
            return;
        }
        for (File file : files) {
            if (!Arrays.asList(used).contains(file.toPath())
                    && file.lastModified() < System.currentTimeMillis() - KEEP_UNPACKED_MILLIS) {
                // Fails on Windows while another game uses it, which is as it should be
                file.delete();
            }
        }
    }

    private static byte[] read(InputStream in) throws IOException {
        try (InputStream source = in) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buffer = new byte[8192];
            int read;
            while ((read = source.read(buffer)) >= 0) {
                out.write(buffer, 0, read);
            }
            return out.toByteArray();
        }
    }

    private static String versionOf(Path jar) throws IOException {
        try (JarFile file = new JarFile(jar.toFile())) {
            return versionOf(file);
        }
    }

    private static String versionOf(JarFile jar) throws IOException {
        Manifest manifest = jar.getManifest();
        String version = manifest == null ? null : manifest.getMainAttributes().getValue("Implementation-Version");
        if (version == null) {
            throw new IOException(jar.getName() + " does not say its version");
        }
        return version;
    }

    /** Number by number, so that 1.10.0 is newer than 1.9.3. */
    static int compareVersions(String a, String b) {
        String[] left = a.split("[^0-9]+");
        String[] right = b.split("[^0-9]+");
        for (int i = 0; i < Math.max(left.length, right.length); i++) {
            int compared = Integer.compare(number(left, i), number(right, i));
            if (compared != 0) {
                return compared;
            }
        }
        return 0;
    }

    private static int number(String[] parts, int index) {
        return index < parts.length && !parts[index].isEmpty() ? Integer.parseInt(parts[index]) : 0;
    }

    /** Into {@code ~/.tabstats/agent.log}, as the game has no log yet. {@link Agent} has its own copy of this. */
    private static void log(String message, Throwable cause) {
        StringWriter text = new StringWriter();
        text.append("[TabStats] ").append(message).append(System.lineSeparator());
        if (cause != null) {
            cause.printStackTrace(new PrintWriter(text, true));
        }
        System.out.print(text);
        try {
            Files.write(Paths.get(System.getProperty("user.home"), ".tabstats", "agent.log"),
                    text.toString().getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // It stands in the output of the game at least
        }
    }
}
