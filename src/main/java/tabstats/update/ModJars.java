package tabstats.update;

import tabstats.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * The TabStats jars in Weave's mods folders, and swapping them for a new one.
 *
 * <p>Weave reads every {@code *.jar} in {@code ~/.weave/mods} and {@code ~/.weave/mods/<version>},
 * remaps it into a cache of its own and runs the game from that copy, so the jar in the mods
 * folder is not held open while the game runs - not even on Windows - and can be replaced right
 * away. The new version loads on the next start.
 */
public final class ModJars {
    private ModJars() {
    }

    /** Where Weave looks: the version folder first, since that is where the installer puts TabStats. */
    public static List<File> weaveModFolders(String minecraftVersion) {
        String configured = System.getProperty("weave.mods.directory");
        File mods = configured != null && !configured.trim().isEmpty()
                ? new File(configured.trim())
                : new File(new File(System.getProperty("user.home"), ".weave"), "mods");
        return Arrays.asList(new File(mods, minecraftVersion), mods);
    }

    /** Every TabStats jar in the folders, the folders searched in order. */
    public static List<File> find(List<File> folders) {
        List<File> jars = new ArrayList<>();
        for (File folder : folders) {
            File[] files = folder.listFiles();
            if (files == null) {
                continue;
            }

            Arrays.sort(files);
            for (File file : files) {
                if (file.isFile() && Release.isModJar(file.getName())) {
                    jars.add(file);
                }
            }
        }
        return jars;
    }

    /**
     * The folder the running TabStats was loaded from: the one holding the jar of this version,
     * or else the one holding any TabStats jar. Null when there is none, which means the mod was
     * loaded from somewhere this cannot see, and an update would add a second copy.
     */
    public static File installFolder(List<File> jars, String currentVersion) {
        String currentName = Release.jarNameOf(currentVersion);
        for (File jar : jars) {
            if (jar.getName().equalsIgnoreCase(currentName)) {
                return jar.getParentFile();
            }
        }
        return jars.isEmpty() ? null : jars.get(0).getParentFile();
    }

    /**
     * Moves the verified download into {@code folder} as {@code jarName} and takes away every other
     * TabStats jar in {@code folders}, so Weave finds exactly one on the next start.
     *
     * <p>The old jars are first only renamed to something Weave does not read. If one of them cannot
     * be, or the new one cannot be put in place, they all get their names back: the version that
     * worked is still there, and never two copies of the mod fighting over the same hooks.
     *
     * @throws IOException when the swap did not happen; the old jars are then as they were
     */
    public static File replace(File download, File folder, String jarName, List<File> folders) throws IOException {
        File target = new File(folder, jarName);
        List<File> old = new ArrayList<>(find(folders));
        if (target.exists() && old.stream().noneMatch(jar -> jar.getAbsoluteFile().equals(target.getAbsoluteFile()))) {
            old.add(target);
        }

        List<File> renamed = new ArrayList<>();
        try {
            for (File jar : old) {
                Files.move(jar.toPath(), asideOf(jar).toPath(), StandardCopyOption.REPLACE_EXISTING);
                renamed.add(jar);
            }
            Files.move(download.toPath(), target.toPath());
        } catch (IOException ex) {
            for (File jar : renamed) {
                try {
                    Files.move(asideOf(jar).toPath(), jar.toPath(), StandardCopyOption.REPLACE_EXISTING);
                } catch (IOException stuck) {
                    Log.error("Could not rename " + asideOf(jar) + " back to " + jar.getName(), stuck);
                    ex.addSuppressed(stuck);
                }
            }
            throw ex;
        }

        for (File jar : renamed) {
            try {
                Files.deleteIfExists(asideOf(jar).toPath());
            } catch (IOException ex) {
                // Weave does not load it under that name, so it only takes up space
                Log.warn("Could not delete " + asideOf(jar), ex);
            }
        }
        return target;
    }

    /** Where an old jar waits during the swap; Weave reads nothing but {@code *.jar}. */
    private static File asideOf(File jar) {
        return new File(jar.getPath() + ".old");
    }
}
