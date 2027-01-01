package tabstats.agent;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.TimeUnit;
import java.util.jar.Attributes;
import java.util.jar.JarFile;
import java.util.jar.JarOutputStream;
import java.util.jar.Manifest;
import java.util.zip.ZipEntry;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Starts the finished jar with {@code -javaagent} in a Java of its own, where {@link FakeLunar} loads the classes of
 * Minecraft 1.8.9 the way Lunar does.
 */
class AgentTest {
    @TempDir
    Path folder;
    private Path home;
    private Path jar;

    @BeforeEach
    void install() throws IOException {
        // A space and an umlaut, as they come in user names
        this.home = Files.createDirectories(this.folder.resolve("J\u00fcrgen M"));
        this.jar = this.folder.resolve("TabStats.jar");
        Files.copy(Paths.get(System.getProperty("tabstats.test.bundle")), this.jar);
    }

    private String run(String... extraClasspath) throws Exception {
        return run(Collections.emptyList(), extraClasspath);
    }

    /** @param gameArguments what Lunar gives to the game */
    private String run(List<String> gameArguments, String... extraClasspath) throws Exception {
        return run(Collections.emptyList(), gameArguments, extraClasspath);
    }

    private String run(List<String> jvmArguments, List<String> gameArguments, String... extraClasspath) throws Exception {
        List<String> classpath = new ArrayList<>(Arrays.asList(extraClasspath));
        for (String entry : System.getProperty("java.class.path").split(File.pathSeparator)) {
            // The agent has to come out of the jar
            if (!Files.exists(Paths.get(entry, "tabstats/agent/Launcher.class"))) {
                classpath.add(entry);
            }
        }
        // In a file, as the classpath is too long for the command line of Windows
        Path arguments = this.folder.resolve("java.args");
        Files.write(arguments, Collections.singletonList(
                "-cp \"" + String.join(File.pathSeparator, classpath).replace("\\", "\\\\") + "\""), StandardCharsets.UTF_8);
        Path output = this.folder.resolve("output.txt");
        List<String> command = new ArrayList<>(Arrays.asList(
                Paths.get(System.getProperty("java.home"), "bin", "java").toString(),
                "-javaagent:" + this.jar, "-Duser.home=" + this.home, "@" + arguments));
        command.addAll(jvmArguments);
        command.add(FakeLunar.class.getName());
        command.addAll(gameArguments);
        Process process = new ProcessBuilder(command)
                .directory(this.folder.toFile()).redirectErrorStream(true).redirectOutput(output.toFile()).start();
        boolean ended = process.waitFor(60, TimeUnit.SECONDS);
        process.destroyForcibly();
        String text = new String(Files.readAllBytes(output), StandardCharsets.UTF_8);
        assertTrue(ended, text);
        assertEquals(0, process.exitValue(), text);
        return text;
    }

    private String log() throws IOException {
        return new String(Files.readAllBytes(this.home.resolve(".tabstats/agent.log")), StandardCharsets.UTF_8);
    }

    /** The jar as another version, with one entry left out if need be. */
    private void writeUpdate(String version, String leftOut) throws IOException {
        try (JarFile from = new JarFile(this.jar.toFile())) {
            Manifest manifest = new Manifest(from.getManifest());
            manifest.getMainAttributes().put(Attributes.Name.IMPLEMENTATION_VERSION, version);
            try (JarOutputStream to = new JarOutputStream(Files.newOutputStream(update()), manifest)) {
                for (ZipEntry entry : Collections.list(from.entries())) {
                    if (entry.isDirectory() || entry.getName().equals(JarFile.MANIFEST_NAME) || entry.getName().equals(leftOut)) {
                        continue;
                    }
                    to.putNextEntry(new ZipEntry(entry.getName()));
                    try (InputStream in = from.getInputStream(entry)) {
                        byte[] buffer = new byte[8192];
                        int read;
                        while ((read = in.read(buffer)) >= 0) {
                            to.write(buffer, 0, read);
                        }
                    }
                }
            }
        }
    }

    private Path update() {
        return this.folder.resolve("TabStats.jar.update");
    }

    @Test
    void theModGetsIntoTheGameAndItsHooksWork() throws Exception {
        String output = run();
        assertTrue(output.contains("PROBE OK"), output);
        assertTrue(log().contains("TabStats is in the game"), log());
        assertFalse(log().contains("MISSING"), log());
        for (MinecraftHooks.Hook hook : MinecraftHooks.ALL) {
            assertTrue(log().contains("Hooked " + hook), log());
        }

        // A second start uses what is unpacked already
        assertTrue(run().contains("PROBE OK"));
        assertEquals(2, this.home.resolve(".tabstats/cache").toFile().list().length);
    }

    @Test
    void aNewerUpdateIsUsedAndCanBeReplacedMeanwhile() throws Exception {
        writeUpdate("99.0.0", null);
        assertTrue(run("replace-update:" + update()).contains("PROBE OK"));
        assertTrue(log().contains("Launcher starts TabStats 99.0.0 from " + update()), log());
    }

    @Test
    void anOlderUpdateIsRemoved() throws Exception {
        writeUpdate("0.0.1", null);
        assertTrue(run().contains("PROBE OK"));
        assertFalse(Files.exists(update()));
        assertFalse(log().contains("0.0.1"), log());
    }

    @Test
    void withABrokenUpdateTheInstalledVersionStarts() throws Exception {
        writeUpdate("99.0.0", "inner/agent.jar");
        assertTrue(run().contains("PROBE OK"));
        assertTrue(log().contains("does not start"), log());

        Files.write(update(), new byte[]{1, 2, 3});
        assertTrue(run().contains("PROBE OK"));
    }

    @Test
    void staysOffWhenWeaveLoadsAnotherTabStats() throws Exception {
        Path weave = this.folder.resolve("weave/net/weavemc/loader/impl/bootstrap/AgentKt.class");
        Files.createDirectories(weave.getParent());
        Files.createFile(weave);
        Path mods = Files.createDirectories(this.home.resolve(".weave/mods/1.8.9"));
        Files.createFile(mods.resolve("TabStats-weave-1.7.1.jar"));

        assertTrue(run(this.folder.resolve("weave").toString()).contains("PROBE NOT THERE"));
        assertTrue(log().contains("stays off"), log());

        // Other mods of Weave are no reason to
        Files.move(mods.resolve("TabStats-weave-1.7.1.jar"), mods.resolve("Other.jar"), StandardCopyOption.REPLACE_EXISTING);
        assertTrue(run(this.folder.resolve("weave").toString()).contains("PROBE OK"));
    }

    @Test
    void startsOnceWhenItIsInTheArgumentsTwice() throws Exception {
        Path second = Files.copy(this.jar, this.folder.resolve("ts.jar"));
        String output = run(Collections.singletonList("-javaagent:" + second), Collections.emptyList());
        assertTrue(output.contains("PROBE OK"), output);
        assertEquals(2, log().split("Waiting for the game", -1).length, log());
        assertTrue(log().contains("twice"), log());
    }

    @Test
    void staysOffInOtherVersions() throws Exception {
        assertTrue(run(Arrays.asList("--version", "1.12.2")).contains("PROBE NOT THERE"));
        assertTrue(log().contains("This is Minecraft 1.12"), log());
        assertTrue(run(Arrays.asList("--version", "1.8.9")).contains("PROBE OK"));
    }

    @Test
    void theGameStartsWithoutTheModWhenItCannotBeAdded() throws Exception {
        assertTrue(run("no-addurl").contains("PROBE NOT THERE"));
        assertTrue(log().contains("NoSuchMethodException"), log());
        assertFalse(log().contains("Hooked"), log());
    }
}
