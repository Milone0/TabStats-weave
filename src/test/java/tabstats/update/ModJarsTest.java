package tabstats.update;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.channels.FileLock;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModJarsTest {
    @TempDir
    Path mods;

    private File versionFolder() {
        File folder = this.mods.resolve("1.8.9").toFile();
        folder.mkdirs();
        return folder;
    }

    private List<File> folders() {
        return Arrays.asList(versionFolder(), this.mods.toFile());
    }

    private static File write(File folder, String name, String content) throws IOException {
        File file = new File(folder, name);
        Files.write(file.toPath(), content.getBytes(StandardCharsets.UTF_8));
        return file;
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    @Test
    void findsOnlyTabStatsJarsInBothFolders() throws IOException {
        write(versionFolder(), "TabStats-1.3.0-weave.7.jar", "old");
        write(versionFolder(), "OtherMod.jar", "x");
        write(versionFolder(), "TabStats-weave-1.7.0.jar.download", "x");
        write(this.mods.toFile(), "TabStats-1.2.0.jar", "older");

        List<File> jars = ModJars.find(folders());
        assertEquals(2, jars.size());
        assertEquals("TabStats-1.3.0-weave.7.jar", jars.get(0).getName());
        assertEquals("TabStats-1.2.0.jar", jars.get(1).getName());
    }

    @Test
    void installsWhereTheRunningVersionLies() throws IOException {
        write(this.mods.toFile(), "TabStats-weave-1.7.0.jar", "old");
        write(versionFolder(), "TabStats-1.2.0.jar", "older");

        List<File> jars = ModJars.find(folders());
        assertEquals(this.mods.toFile(), ModJars.installFolder(jars, "1.7.0"));
        assertEquals(versionFolder(), ModJars.installFolder(jars, "9.9.9"));
        assertNull(ModJars.installFolder(ModJars.find(Arrays.asList(this.mods.resolve("none").toFile())), "1.7.0"));
    }

    @Test
    void replaceLeavesExactlyTheNewJar() throws IOException {
        File folder = versionFolder();
        write(folder, "TabStats-1.3.0-weave.7.jar", "old");
        write(this.mods.toFile(), "TabStats-1.2.0.jar", "older");
        write(folder, "OtherMod.jar", "keep");
        File download = write(folder, "TabStats-weave-1.7.0.jar.download", "new");

        File installed = ModJars.replace(download, folder, "TabStats-weave-1.7.0.jar", folders());

        assertEquals(new File(folder, "TabStats-weave-1.7.0.jar"), installed);
        assertEquals("new", read(installed));
        assertFalse(download.exists());
        assertEquals(Arrays.asList(installed), ModJars.find(folders()));
        assertTrue(new File(folder, "OtherMod.jar").exists());
    }

    @Test
    void anOldJarThatCannotBeDeletedKeepsTheOldVersion() throws IOException {
        // Only Windows refuses to delete a file another handle has open
        org.junit.jupiter.api.Assumptions.assumeTrue(System.getProperty("os.name").toLowerCase().contains("win"));

        File folder = versionFolder();
        File old = write(folder, "TabStats-1.3.0-weave.7.jar", "old");
        File download = write(folder, "TabStats-weave-1.7.0.jar.download", "new");

        try (RandomAccessFile open = new RandomAccessFile(old, "rw"); FileLock ignored = open.getChannel().lock()) {
            assertThrows(IOException.class,
                    () -> ModJars.replace(download, folder, "TabStats-weave-1.7.0.jar", folders()));
        }

        assertEquals(Arrays.asList(old), ModJars.find(folders()));
        assertEquals("old", read(old));
    }

    @Test
    void anOldJarThatCannotBeTouchedLeavesEverythingAsItWas() throws IOException {
        File folder = versionFolder();
        File first = write(folder, "TabStats-1.3.0-weave.7.jar", "old");
        File stuck = write(this.mods.toFile(), "TabStats-1.2.0.jar", "older");
        File download = write(folder, "TabStats-weave-1.7.0.jar.download", "new");

        assertTrue(this.mods.toFile().setWritable(false));
        try {
            // Windows, and root, write into the folder all the same
            org.junit.jupiter.api.Assumptions.assumeFalse(Files.isWritable(this.mods));
            assertThrows(IOException.class,
                    () -> ModJars.replace(download, folder, "TabStats-weave-1.7.0.jar", folders()));
        } finally {
            assertTrue(this.mods.toFile().setWritable(true));
        }

        assertEquals(Arrays.asList(first, stuck), ModJars.find(folders()));
        assertEquals("old", read(first));
    }

    @Test
    void aDownloadThatCannotBeMovedPutsTheOldJarsBack() throws IOException {
        File folder = versionFolder();
        File old = write(folder, "TabStats-1.3.0-weave.7.jar", "old");
        File sameName = write(folder, "TabStats-weave-1.7.0.jar", "same");

        assertThrows(IOException.class, () -> ModJars.replace(new File(folder, "gone.download"), folder,
                "TabStats-weave-1.7.0.jar", folders()));

        assertEquals(Arrays.asList(old, sameName), ModJars.find(folders()));
        assertEquals("same", read(sameName));
    }

    @Test
    void nothingIsLeftLyingAroundAfterwards() throws IOException {
        File folder = versionFolder();
        write(folder, "TabStats-weave-1.7.0.jar", "same");
        File download = write(folder, "TabStats-weave-1.7.0.jar.download", "new");

        File installed = ModJars.replace(download, folder, "TabStats-weave-1.7.0.jar", folders());

        assertEquals("new", read(installed));
        assertEquals(1, folder.list().length);
    }
}
