package tabstats.update;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.jar.JarFile;
import java.util.jar.Manifest;

/**
 * The jar Lunar starts, and the place next to it where an update waits.
 *
 * <p>Windows keeps the jar locked while the game runs, so it is not replaced: {@code tabstats.agent.Launcher}
 * looks for {@code <jar>.update} on the next start and uses it when it is newer. That one is not held open, as it
 * is unpacked first, so the update after it can take its place.
 */
final class InstalledJar {
    /** Set by the Launcher. */
    private static final String JAR_PROPERTY = "tabstats.jar";
    /** What the Launcher of any version takes out of the jar. */
    private static final String[] NEEDED = {"tabstats/agent/Launcher.class", "inner/agent.jar", "inner/mod.jar"};

    private InstalledJar() {
    }

    /** Null when the mod was not started by the Launcher, as in a test. */
    static File get() {
        String path = System.getProperty(JAR_PROPERTY);
        return path == null ? null : new File(path);
    }

    /** Where to download to; the Launcher does not look at it. */
    static File downloadFor(File installed) {
        return new File(installed.getPath() + ".download");
    }

    /**
     * Checks that the download is a TabStats jar of that version, and has it start next time.
     *
     * @throws IOException when it is not, or cannot be put there; what was there before is still there then
     */
    static File putUpdate(File download, String version, File installed) throws IOException {
        try (JarFile jar = new JarFile(download)) {
            for (String entry : NEEDED) {
                if (jar.getEntry(entry) == null) {
                    throw new IOException("download is not a TabStats jar");
                }
            }
            // The Launcher goes by this and would pass over one that is not newer
            Manifest manifest = jar.getManifest();
            String actual = manifest == null ? null : manifest.getMainAttributes().getValue("Implementation-Version");
            if (!version.equals(actual)) {
                throw new IOException("download is version " + actual + ", not " + version);
            }
        }

        File update = new File(installed.getPath() + ".update");
        Files.move(download.toPath(), update.toPath(), StandardCopyOption.REPLACE_EXISTING);
        return update;
    }
}
