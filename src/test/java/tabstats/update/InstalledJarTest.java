package tabstats.update;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.jar.JarFile;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;

/** With the jar the build made. */
class InstalledJarTest {
    @TempDir
    Path folder;
    private File installed;
    private File download;
    private File update;

    @BeforeEach
    void download() throws IOException {
        this.installed = Files.write(this.folder.resolve("TabStats.jar"), new byte[]{1}).toFile();
        this.download = InstalledJar.downloadFor(this.installed);
        this.update = this.folder.resolve("TabStats.jar.update").toFile();
        Files.copy(Paths.get(System.getProperty("tabstats.test.bundle")), this.download.toPath());
    }

    private String version() throws IOException {
        try (JarFile jar = new JarFile(this.download)) {
            return jar.getManifest().getMainAttributes().getValue("Implementation-Version");
        }
    }

    @Test
    void anUpdateWaitsNextToTheInstalledJar() throws IOException {
        Files.write(this.update.toPath(), new byte[]{2});
        long size = this.download.length();

        assertEquals(this.update, InstalledJar.putUpdate(this.download, version(), this.installed));
        assertEquals(size, this.update.length());
        assertFalse(this.download.exists());
        assertArrayEquals(new byte[]{1}, Files.readAllBytes(this.installed.toPath()));
    }

    @Test
    void anotherVersionThanTheReleaseSaysIsTurnedDown() {
        assertThrows(IOException.class, () -> InstalledJar.putUpdate(this.download, "99.0.0", this.installed));
        assertFalse(this.update.exists());
    }

    @Test
    void aJarThatIsNotTabStatsIsTurnedDown() throws IOException {
        String version = version();
        Files.write(this.update.toPath(), new byte[]{2});
        Files.write(this.download.toPath(), new byte[]{3});
        assertThrows(IOException.class, () -> InstalledJar.putUpdate(this.download, version, this.installed));
        assertArrayEquals(new byte[]{2}, Files.readAllBytes(this.update.toPath()));
    }
}
