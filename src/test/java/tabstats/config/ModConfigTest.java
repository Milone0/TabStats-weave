package tabstats.config;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ModConfigTest {
    /** Valid JSON but for the comma missing after the Urchin key. */
    private static final String MISSING_COMMA = "{\n"
            + "  \"ModEnabled\": true,\n"
            + "  \"ApiKey\": \"hypixel-key\",\n"
            + "  \"UrchinApiKey\": \"urchin-key\"\n"
            + "  \"XadiaApiKey\": \"xadia-key\"\n"
            + "}";

    @TempDir
    Path folder;

    private File configFile() {
        return this.folder.resolve("config.json").toFile();
    }

    private ModConfig loaded() {
        ModConfig config = new ModConfig(configFile());
        config.init();
        return config;
    }

    private static void write(File file, String text) throws IOException {
        long before = file.exists() ? file.lastModified() : 0L;
        Files.write(file.toPath(), text.getBytes(StandardCharsets.UTF_8));
        // A hand edit is noticed by its modification time, which some file systems keep in seconds
        assertTrue(file.setLastModified(Math.max(before, System.currentTimeMillis()) + 2_000L));
    }

    private static String read(File file) throws IOException {
        return new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
    }

    private File brokenCopy() {
        return new File(configFile().getPath() + ModConfig.UNREADABLE_COPY_SUFFIX);
    }

    @Test
    void aTagKeyEditedByHandIsPickedUp() throws IOException {
        write(configFile(), "{ \"UrchinApiKey\": \"old\", \"XadiaApiKey\": \"same\" }");
        ModConfig config = loaded();
        write(configFile(), "{ \"UrchinApiKey\": \"new\", \"XadiaApiKey\": \"same\" }");

        assertEquals("new", config.getUrchinApiKey());
        assertEquals("same", config.getXadiaApiKey());
    }

    @Test
    void aMissingFileIsCreatedWithDefaults() throws IOException {
        ModConfig config = loaded();

        assertTrue(configFile().exists());
        assertEquals("", config.getApiKey());
        assertTrue(new JsonParser().parse(read(configFile())).isJsonObject());
    }

    @Test
    void keysSurviveASaveAndALoad() {
        ModConfig config = loaded();
        config.setApiKey("hypixel-key");
        config.setUrchinApiKey("urchin-key");
        config.setXadiaApiKey("xadia-key");
        config.save();

        ModConfig reloaded = loaded();
        assertEquals("hypixel-key", reloaded.getApiKey());
        assertEquals("urchin-key", reloaded.getUrchinApiKey());
        assertEquals("xadia-key", reloaded.getXadiaApiKey());
    }

    @Test
    void savingLeavesNoTemporaryFileBehind() {
        ModConfig config = loaded();
        config.setApiKey("hypixel-key");
        config.save();

        assertFalse(new File(configFile().getPath() + ".tmp").exists());
    }

    @Test
    void anUnreadableFileAtStartStillGivesUpItsKeys() throws IOException {
        write(configFile(), MISSING_COMMA);

        ModConfig config = loaded();

        assertEquals("hypixel-key", config.getApiKey());
        assertEquals("urchin-key", config.getUrchinApiKey());
        assertEquals("xadia-key", config.getXadiaApiKey());
    }

    @Test
    void anUnreadableFileIsCopiedBeforeTheNextSaveWritesOverIt() throws IOException {
        write(configFile(), MISSING_COMMA);

        ModConfig config = loaded();
        config.save();

        assertEquals(MISSING_COMMA, read(brokenCopy()));
        JsonObject saved = new JsonParser().parse(read(configFile())).getAsJsonObject();
        assertEquals("hypixel-key", saved.get("ApiKey").getAsString());
        assertEquals("urchin-key", saved.get("UrchinApiKey").getAsString());
    }

    @Test
    void aHandEditThatBreaksTheFileKeepsTheKeysInUse() throws IOException {
        ModConfig config = loaded();
        config.setModEnabled(false);
        config.setApiKey("hypixel-key");
        config.setUrchinApiKey("urchin-key");
        config.save();

        write(configFile(), "{ \"ApiKey\": \"hypixel-key\", oops");

        assertEquals("hypixel-key", config.getApiKey());
        assertEquals("urchin-key", config.getUrchinApiKey());
        assertTrue(brokenCopy().exists());

        // ...and the next save writes them back rather than empty ones
        config.save();
        JsonObject saved = new JsonParser().parse(read(configFile())).getAsJsonObject();
        assertEquals("hypixel-key", saved.get("ApiKey").getAsString());
        assertEquals("urchin-key", saved.get("UrchinApiKey").getAsString());
    }

    @Test
    void anEmptyFileKeepsTheKeysInUseAndIsNotCopied() throws IOException {
        ModConfig config = loaded();
        config.setModEnabled(false);
        config.setApiKey("hypixel-key");
        config.save();

        write(configFile(), "");

        assertEquals("hypixel-key", config.getApiKey());
        assertFalse(brokenCopy().exists());
    }

    @Test
    void aSaveRightAfterABreakingHandEditStillKeepsACopy() throws IOException {
        ModConfig config = loaded();
        config.setModEnabled(false);
        config.save();

        // No key was asked for in between, so the edit was never read
        write(configFile(), MISSING_COMMA);
        config.save();

        assertEquals(MISSING_COMMA, read(brokenCopy()));
    }

    @Test
    void aValidHandEditIsStillPickedUp() throws IOException {
        ModConfig config = loaded();
        config.setModEnabled(false);
        config.setApiKey("old-key");
        config.save();

        write(configFile(), "{ \"ApiKey\": \"new-key\" }");

        assertEquals("new-key", config.getApiKey());
    }

    @Test
    void aByteOrderMarkInFrontIsNoReasonToCallTheFileUnreadable() throws IOException {
        write(configFile(), "\uFEFF{ \"ApiKey\": \"hypixel-key\", \"BedAlert\": true, \"ObsidianAlert\": true }");

        ModConfig config = loaded();

        assertEquals("hypixel-key", config.getApiKey());
        assertTrue(config.isBedAlertEnabled());
        assertTrue(config.isObsidianAlertEnabled());
        assertFalse(brokenCopy().exists());
    }

    @Test
    void salvagingDoesNotMistakeOneKeyForAnother() {
        JsonObject keys = ModConfig.salvageKeys("{\"UrchinApiKey\": \"urchin-key\" broken");

        assertEquals("urchin-key", keys.get("UrchinApiKey").getAsString());
        assertFalse(keys.has("ApiKey"));
    }
}
