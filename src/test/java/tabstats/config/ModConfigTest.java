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
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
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

    /** A folder in the file's place is there but cannot be read, like a file another program has locked. */
    private File lock() throws IOException {
        File aside = this.folder.resolve("aside.json").toFile();
        Files.move(configFile().toPath(), aside.toPath());
        Files.createDirectory(configFile().toPath());
        return aside;
    }

    private void unlock(File aside) throws IOException {
        Files.delete(configFile().toPath());
        Files.move(aside.toPath(), configFile().toPath());
    }

    private JsonObject saved() throws IOException {
        return new JsonParser().parse(read(configFile())).getAsJsonObject();
    }

    @Test
    void aFileLockedAtStartIsNotSavedOver() throws IOException {
        write(configFile(), "{ \"ModEnabled\": false, \"ApiKey\": \"hypixel-key\", \"BedAlert\": true }");
        File aside = lock();
        ModConfig config = loaded();
        config.save();
        assertTrue(configFile().isDirectory());

        unlock(aside);
        config.retry();

        assertEquals("hypixel-key", config.getApiKey());
        assertTrue(config.isBedAlertEnabled());
        assertEquals("hypixel-key", saved().get("ApiKey").getAsString());
        assertTrue(saved().get("BedAlert").getAsBoolean());
    }

    @Test
    void nicksAreRememberedPerAccount() throws IOException {
        write(configFile(), "{ \"ModEnabled\": true }");
        ModConfig config = loaded();
        assertNull(config.getNick("a"));
        config.setNick("a", "Sneaky");
        config.setNick("b", "Hidden");
        config.save();

        ModConfig after = loaded();
        assertEquals("Sneaky", after.getNick("a"));
        after.setNick("a", null);
        after.save();
        assertNull(loaded().getNick("a"));
        assertEquals("Hidden", loaded().getNick("b"));
    }

    @Test
    void aNickTakenWhileTheFileIsLockedReplacesTheStoredOne() throws IOException {
        write(configFile(), "{ \"ModEnabled\": false, \"Nicks\": { \"a\": \"Older\", \"b\": \"Hidden\" } }");
        File aside = lock();
        ModConfig config = loaded();
        config.setNick("a", "Newer");
        config.save();
        unlock(aside);
        config.retry();

        assertEquals("Newer", loaded().getNick("a"));
        assertEquals("Hidden", loaded().getNick("b"));
    }

    @Test
    void nameMentionsAreOnUntilSwitchedOff() throws IOException {
        write(configFile(), "{ \"ModEnabled\": true }");
        ModConfig config = loaded();
        assertTrue(config.isMentionStatsEnabled());

        config.setMentionStatsEnabled(false);
        config.save();
        assertFalse(saved().get("MentionStats").getAsBoolean());
        assertFalse(loaded().isMentionStatsEnabled());
    }

    @Test
    void nameCompletionIsOnUntilSwitchedOff() throws IOException {
        write(configFile(), "{ \"ModEnabled\": true }");
        ModConfig config = loaded();
        assertTrue(config.isNameCompletionEnabled());

        config.setNameCompletionEnabled(false);
        config.save();
        assertFalse(saved().get("NameCompletion").getAsBoolean());
        assertFalse(loaded().isNameCompletionEnabled());
    }

    @Test
    void autoClaimIsOffUntilSwitchedOnAndItsSettingsAreKept() throws IOException {
        write(configFile(), "{ \"RewardRanking\": [\"DUST\", \"dust\", 5, \"GONE\", \"SOULS\"] }");
        ModConfig config = loaded();
        assertFalse(config.isAutoClaimEnabled());
        assertEquals(0, config.getRewardRanking().placeOf(RewardKind.DUST));
        assertEquals(1, config.getRewardRanking().placeOf(RewardKind.SOULS));
        assertEquals(RewardKind.values().length, config.getRewardRanking().getOrder().size());

        config.setAutoClaimEnabled(true);
        assertFalse(config.isAutoClaimEnabled(), "no rank yet");
        config.setRank(HypixelRank.VIP_PLUS);
        config.setAutoClaimEnabled(true);
        config.getRewardRanking().moveUp(1);
        config.save();
        ModConfig again = loaded();
        assertTrue(again.isAutoClaimEnabled());
        assertEquals(HypixelRank.VIP_PLUS, again.getRank());
        assertEquals(0, again.getRewardRanking().placeOf(RewardKind.SOULS));
    }

    @Test
    void theRulesSkipWhatTheSourceInUseLacks() throws IOException {
        write(configFile(), "{ \"StatsSource\": \"hypixel\", \"ApiKey\": \"key\" }");
        ModConfig config = loaded();
        for (PlayerRules rules : new PlayerRules[]{config.getShoutSettings(), config.getRequeueSettings()}) {
            config.setStatsSource(StatsSource.HYPIXEL);
            assertFalse(rules.isLacking("WS"));
            config.setStatsSource(StatsSource.BORDIC);
            assertTrue(rules.isLacking("WS"));
            assertTrue(rules.isLacking("BWS"));
            assertFalse(rules.isLacking("FKDR"));
        }

        write(configFile(), "{ \"StatsSource\": \"hypixel\", \"ApiKey\": \"\" }");
        assertTrue(loaded().getShoutSettings().isLacking("WS"), "without a key it is Bordic");
    }

    @Test
    void autoRequeueStaysAsItWasLeftWhenTheFileHadPlayersAndMapsOff() throws IOException {
        for (boolean enabled : new boolean[]{false, true}) {
            write(configFile(), "{ \"AutoRequeue\": { \"Enabled\": " + enabled + ", \"Players\": false, \"Maps\": false } }");
            RequeueSettings settings = loaded().getRequeueSettings();
            assertFalse(settings.isEnabled(), "nothing counted, so it was off");

            ModConfig config = loaded();
            config.getRequeueSettings().setEnabled(true);
            config.save();
            settings = loaded().getRequeueSettings();
            assertTrue(settings.isEnabled());
            assertTrue(settings.isPlayers());
            assertTrue(settings.isMaps());

            config = loaded();
            config.getRequeueSettings().setMaps(false);
            config.save();
            settings = loaded().getRequeueSettings();
            assertTrue(settings.isEnabled());
            assertTrue(settings.isPlayers());
            assertFalse(settings.isMaps());

            config = loaded();
            config.getRequeueSettings().setEnabled(false);
            config.save();
            assertFalse(loaded().getRequeueSettings().isEnabled());
        }
    }

    /** As it was left by the version before there was a rank to choose. */
    @Test
    void autoClaimThatWasOnWithoutARankIsOff() throws IOException {
        write(configFile(), "{ \"AutoClaimReward\": true, \"Rank\": \"KING\" }");
        ModConfig config = loaded();
        assertNull(config.getRank());
        assertFalse(config.isAutoClaimEnabled());

        config.setRank(HypixelRank.VIP);
        config.save();
        assertFalse(loaded().isAutoClaimEnabled(), "it was off in the menu");
    }

    @Test
    void aSaveAfterAFailedStartReadsTheFileFirst() throws IOException {
        write(configFile(), "{ \"ModEnabled\": false, \"ApiKey\": \"hypixel-key\" }");
        File aside = lock();
        ModConfig config = loaded();
        unlock(aside);

        config.setUrchinApiKey("urchin-key");
        config.save();

        assertEquals("hypixel-key", saved().get("ApiKey").getAsString());
        assertEquals("urchin-key", saved().get("UrchinApiKey").getAsString());
        assertFalse(saved().get("ModEnabled").getAsBoolean());
    }

    @Test
    void aHandEditThatIsLockedAtFirstIsStillPickedUp() throws IOException {
        write(configFile(), "{ \"ModEnabled\": false, \"ApiKey\": \"old-key\" }");
        ModConfig config = loaded();
        write(configFile(), "{ \"ModEnabled\": false, \"ApiKey\": \"new-key\" }");
        File aside = lock();
        assertTrue(configFile().setLastModified(aside.lastModified()));

        assertEquals("old-key", config.getApiKey());
        config.setBedAlertEnabled(true);
        config.save();
        unlock(aside);
        config.retry();

        assertEquals("new-key", config.getApiKey());
        assertEquals("new-key", saved().get("ApiKey").getAsString());
        assertTrue(saved().get("BedAlert").getAsBoolean());
    }

    @Test
    void aSaveThatCannotBeWrittenIsMadeUpFor() throws IOException {
        ModConfig config = loaded();
        config.setModEnabled(false);
        // Something in the place of the temporary file makes the write fail, while reading still works
        File inTheWay = new File(configFile().getPath() + ".tmp");
        assertTrue(new File(inTheWay, "full").mkdirs());

        config.setApiKey("hypixel-key");
        config.save();
        assertEquals("", saved().get("ApiKey").getAsString());
        assertEquals("hypixel-key", config.getApiKey());

        assertTrue(new File(inTheWay, "full").delete() && inTheWay.delete());
        config.retry();

        assertEquals("hypixel-key", saved().get("ApiKey").getAsString());
    }

    @Test
    void aSaveKeepsAKeyEditedByHand() throws IOException {
        ModConfig config = loaded();
        config.setModEnabled(false);
        config.save();
        write(configFile(), "{ \"ApiKey\": \"by-hand\" }");

        config.setBedAlertEnabled(true);
        config.save();

        assertEquals("by-hand", saved().get("ApiKey").getAsString());
        assertTrue(saved().get("BedAlert").getAsBoolean());
    }

    @Test
    void aKeyFromTheMenuWinsOverTheFileAndLeavesTheOthersAlone() throws IOException {
        ModConfig config = loaded();
        config.setModEnabled(false);
        config.setApiKey("old-key");
        config.save();
        write(configFile(), "{ \"ApiKey\": \"old-key\", \"UrchinApiKey\": \"by-hand\" }");

        config.setApiKey("from-menu");
        config.save();

        assertEquals("from-menu", saved().get("ApiKey").getAsString());
        assertEquals("by-hand", saved().get("UrchinApiKey").getAsString());
    }

    /** Collects what the player is told, while there is one. */
    private static final class TellingConfig extends ModConfig {
        private final List<String> told = new ArrayList<>();
        private boolean inGame = true;

        private TellingConfig(File file) {
            super(file);
        }

        @Override
        boolean tellPlayer(String message) {
            if (this.inGame) {
                this.told.add(message);
            }
            return this.inGame;
        }

        private void retry(int times) {
            for (int i = 0; i < times; i++) {
                retry();
            }
        }
    }

    @Test
    void aLockThatLastsIsToldOnce() throws IOException {
        write(configFile(), "{ \"ModEnabled\": false }");
        TellingConfig config = new TellingConfig(configFile());
        config.init();
        File aside = lock();
        config.save();

        config.retry(ModConfig.FAILED_RETRIES_BEFORE_TELLING - 1);
        assertEquals(0, config.told.size());
        config.retry(10);
        assertEquals(1, config.told.size());

        // Over, and locked once more: that is a new one to tell about
        unlock(aside);
        config.retry();
        lock();
        config.save();
        config.retry(10);
        assertEquals(2, config.told.size());
    }

    @Test
    void aLockAtStartIsToldOnceThereIsAPlayer() throws IOException {
        write(configFile(), "{ \"ModEnabled\": false }");
        lock();
        TellingConfig config = new TellingConfig(configFile());
        config.inGame = false;
        config.init();
        config.retry(10);
        assertEquals(0, config.told.size());

        config.inGame = true;
        config.retry(2);
        assertEquals(1, config.told.size());
    }

    @Test
    void aSaveKeepsSettingsEditedByHand() throws IOException {
        ModConfig config = loaded();
        write(configFile(), "{ \"BedAlert\": true, \"TagSources\": [\"urchin\"], \"StatsSource\": \"bordic\","
                + " \"Shout\": { \"MatchAll\": true, \"Minimums\": { \"FKDR\": 9 } }, \"FromALaterVersion\": 5 }");

        config.setObsidianAlertEnabled(true);
        config.getShoutSettings().setAutoShout(true);
        config.save();
        // A second one knows of no edit any more, and must not undo it either
        config.setXadiaVerifiedOnly(false);
        config.save();

        assertTrue(saved().get("BedAlert").getAsBoolean());
        assertEquals("urchin", saved().get("TagSources").getAsJsonArray().get(0).getAsString());
        assertEquals(5, saved().get("FromALaterVersion").getAsInt());
        assertTrue(saved().get("ObsidianAlert").getAsBoolean());
        assertFalse(saved().get("XadiaVerifiedOnly").getAsBoolean());
        JsonObject shout = saved().getAsJsonObject("Shout");
        assertTrue(shout.get("AutoShout").getAsBoolean());
        assertTrue(shout.get("MatchAll").getAsBoolean());
        assertEquals(9.0, shout.getAsJsonObject("Minimums").get("FKDR").getAsDouble());
        assertFalse(shout.getAsJsonObject("Minimums").has("STAR"), "a rule removed by hand stays removed");
    }

    @Test
    void aFileRepairedWhileTheGameRunsIsNotReplacedByDefaults() throws IOException {
        write(configFile(), "{ \"ApiKey\": \"hypixel-key\" \"BedAlert\": true }");
        ModConfig config = loaded();
        write(configFile(), "{ \"ApiKey\": \"hypixel-key\", \"BedAlert\": true }");
        assertEquals("hypixel-key", config.getApiKey());

        config.setObsidianAlertEnabled(true);
        config.save();

        assertTrue(saved().get("BedAlert").getAsBoolean());
        assertTrue(saved().get("ObsidianAlert").getAsBoolean());
    }

    @Test
    void twoGamesAtOnceKeepEachOthersSettings() throws IOException {
        ModConfig first = loaded();
        ModConfig second = loaded();
        second.setBedAlertEnabled(true);
        second.setTagSourceEnabled(TagSource.URCHIN, true);
        second.getStatColumns().toggle("BEDWARS", 0);
        second.save();
        assertTrue(configFile().setLastModified(System.currentTimeMillis() + 5_000L));

        first.setModEnabled(false);
        first.getStatColumns().toggle("DUELS", 0);
        first.save();

        ModConfig after = loaded();
        assertFalse(after.isModEnabled());
        assertTrue(after.isBedAlertEnabled());
        assertEquals(1, saved().get("TagSources").getAsJsonArray().size());
        assertFalse(after.getStatColumns().getColumns("BEDWARS").get(0).isEnabled());
        assertFalse(after.getStatColumns().getColumns("DUELS").get(0).isEnabled());
    }

    @Test
    void aSettingChangedInTheMenuWinsOverTheFileAndCanBeSetBack() throws IOException {
        ModConfig config = loaded();
        write(configFile(), "{ \"BedAlert\": false, \"TabSort\": { \"DUELS\": \"WS\" } }");
        config.setBedAlertEnabled(true);
        config.getStatColumns().cycleSort("BEDWARS");
        config.save();
        assertTrue(saved().get("BedAlert").getAsBoolean());
        assertTrue(saved().getAsJsonObject("TabSort").has("BEDWARS"));

        config.setBedAlertEnabled(false);
        config.getStatColumns().resetToDefaults("BEDWARS");
        config.save();
        assertFalse(saved().get("BedAlert").getAsBoolean());
        assertFalse(saved().getAsJsonObject("TabSort").has("BEDWARS"));
    }

    @Test
    void anUnreadableFileDoesNotSwitchAnythingOn() throws IOException {
        write(configFile(), "{ \"ApiKey\": \"hypixel-key\", \"UrchinApiKey\": \"urchin-key\" \"StatsSource\": \"bordic\" }");
        ModConfig config = new ModConfig(configFile());
        config.init();
        assertEquals("hypixel-key", config.getApiKey());
        assertEquals(StatsSource.BORDIC, config.getStatsSource());
        assertTrue(config.getActiveTagSources().isEmpty());
    }

    @Test
    void savingKeepsTheFilePermissionsAndANewFileIsPrivate() throws IOException {
        org.junit.jupiter.api.Assumptions.assumeTrue(java.nio.file.FileSystems.getDefault()
                .supportedFileAttributeViews().contains("posix"));
        ModConfig config = new ModConfig(configFile());
        config.init();
        assertEquals("rw-------", permissions());

        Files.setPosixFilePermissions(configFile().toPath(), java.nio.file.attribute.PosixFilePermissions.fromString("rw-r-----"));
        config.setBedAlertEnabled(true);
        config.save();
        assertEquals("rw-r-----", permissions());
    }

    private String permissions() throws IOException {
        return java.nio.file.attribute.PosixFilePermissions.toString(Files.getPosixFilePermissions(configFile().toPath()));
    }

    @Test
    void theSortOfAnotherGamemodeEditedInTheFileStays() throws IOException {
        ModConfig config = loaded();
        write(configFile(), "{ \"TabSort\": { \"DUELS\": \"WS\" } }");
        assertTrue(configFile().setLastModified(System.currentTimeMillis() + 5_000L));
        config.getStatColumns().cycleSort("BEDWARS");
        config.save();

        JsonObject sort = saved().getAsJsonObject("TabSort");
        assertEquals("WS", sort.get("DUELS").getAsString());
        assertTrue(sort.has("BEDWARS"));
    }

    @Test
    void aGamemodeWrittenInLowerCaseDoesNotUndoTheMenu() throws IOException {
        write(configFile(), "{ \"TabSort\": { \"bedwars\": \"WS\" }, \"StatColumns\": { \"bedwars\": [\"WS\"] } }");
        ModConfig config = loaded();
        config.getStatColumns().resetToDefaults("BEDWARS");
        config.save();

        assertFalse(saved().getAsJsonObject("StatColumns").has("bedwars"));
        assertFalse(saved().getAsJsonObject("TabSort").has("bedwars"));
    }
}
