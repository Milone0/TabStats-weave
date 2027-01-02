package tabstats.recorder;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.util.Log;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RecorderTest {
    @TempDir
    File folder;

    @AfterEach
    void stop() {
        Recorder.stop();
    }

    private static List<JsonObject> lines(File file) throws IOException {
        List<JsonObject> lines = new ArrayList<>();
        for (String line : Files.readAllLines(file.toPath(), StandardCharsets.UTF_8)) {
            lines.add(new JsonParser().parse(line).getAsJsonObject());
        }
        return lines;
    }

    @Test
    void writesOneObjectALineInOrder() throws IOException {
        Recorder.start(new File(this.folder, "recordings"));
        File file = Recorder.file();
        Recorder.write("chat", "text", "§cHans\n\"quoted\" ▬", "missing", null);
        for (int i = 0; i < 1_000; i++) {
            Recorder.write("count", "n", i);
        }
        Recorder.stop();

        List<JsonObject> lines = lines(file);
        assertEquals(1_001, lines.size());
        assertEquals("§cHans\n\"quoted\" ▬", lines.get(0).get("text").getAsString());
        assertFalse(lines.get(0).has("missing"));
        assertEquals(999, lines.get(1_000).get("n").getAsInt());
    }

    @Test
    void writesOnlyWhatChangedUntilTheNextWorld() throws IOException {
        Recorder.start(this.folder);
        File file = Recorder.file();
        Recorder.changed("bed", "1,2,3", null);
        Recorder.changed("bed", "1,2,3", null);
        Recorder.changed("bed", "4,5,6", "Red");
        Recorder.changed("bed", "1,2,3", "Blue");
        Recorder.changed("bed", "1,2,3", "Blue");
        Recorder.forget();
        Recorder.changed("bed", "1,2,3", "Blue");
        Recorder.stop();
        assertEquals(4, lines(file).size());
    }

    @Test
    void whatIsLoggedAsAProblemIsInThere() throws IOException {
        Log.warn("before");
        Recorder.start(this.folder);
        File file = Recorder.file();
        Log.warn("Could not read a chat line", new IllegalStateException("why"));
        Recorder.stop();
        assertEquals(1, lines(file).size());
        assertTrue(lines(file).get(0).get("trace").getAsString().contains("IllegalStateException: why"));
    }

    @Test
    void theTokenOfTheRewardsWebsiteIsLeftOut() {
        assertEquals("https://x/claim?option=1&_csrf=...&watchedFallback=false",
                Recorder.withoutToken("https://x/claim?option=1&_csrf=a%2Bb-c&watchedFallback=false"));
        assertEquals("https://rewards.hypixel.net/claim-reward/claim?option=1&id=...&activeAd=0&_csrf=...",
                Recorder.withoutToken("https://rewards.hypixel.net/claim-reward/claim?option=1&id=ab12&activeAd=0&_csrf=x"));
        assertEquals("Click https://rewards.hypixel.net/claim-reward/...\n\u00a7ror later",
                Recorder.withoutToken("Click https://rewards.hypixel.net/claim-reward/ab12CD34\n\u00a7ror later"));
        assertEquals("https://x/player?uuid=1", Recorder.withoutToken("https://x/player?uuid=1"));
    }

    @Test
    void endsByItselfWhenTheFileGetsTooLarge() throws Exception {
        Recorder.start(this.folder, 1_000L);
        File file = Recorder.file();
        for (int i = 0; i < 200; i++) {
            Recorder.write("count", "n", i);
        }
        for (int i = 0; i < 100 && Recorder.isOn(); i++) {
            Thread.sleep(20L);
        }
        assertFalse(Recorder.isOn());
        Thread.sleep(100L);
        List<JsonObject> lines = lines(file);
        assertEquals("full", lines.get(lines.size() - 1).get("k").getAsString());
        assertTrue(lines.size() < 100);
    }
}
