package tabstats.playerapi.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.config.ModConfig;
import tabstats.config.StatColumnLayout;
import tabstats.config.TagKind;
import tabstats.config.TagSource;
import tabstats.config.TestConfig;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.api.stats.StatString;
import tabstats.shout.ShoutPlayer;
import tabstats.util.Gamemodes;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** The TAG of players with and without stats, from answers that are there already. */
class TagCellTest {
    private static final UUID SNIPER = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID CLEAN = UUID.fromString("22222222-2222-4222-8222-222222222222");

    @TempDir
    Path folder;
    private TestConfig config;

    @BeforeEach
    void turnUrchinOn() throws IOException {
        Path file = this.folder.resolve("config.json");
        Files.write(file, "{\"UrchinApiKey\":\"key\",\"TagSources\":[\"URCHIN\"]}".getBytes());
        this.config = new TestConfig(file.toFile());

        BlacklistTags.Hit hit = BlacklistTags.urchinHit(Collections.singletonList(
                new UrchinAPI.UrchinReport(UrchinAPI.UrchinReportType.SNIPER, "2026-01-02T10:00:00Z", "test")));
        answer(SNIPER, hit);
        answer(CLEAN, null);
    }

    @AfterEach
    void restore() {
        BlacklistTags.forget(TagSource.URCHIN);
        this.config.close();
    }

    private static void answer(UUID uuid, BlacklistTags.Hit hit) {
        BlacklistTags.answersOf(TagSource.URCHIN).put(uuid.toString().replace("-", ""), new BlacklistTags.Answer(hit));
    }

    private static String tagOf(HPlayer player) {
        return ((StatString) player.getGameStatsByKey(Gamemodes.BEDWARS).get("TAG")).getValue();
    }

    private static ShoutPlayer shout(HPlayer player) {
        return ShoutPlayer.of("Hans", "Red", false, player, Gamemodes.BEDWARS, false);
    }

    @Test
    void aPlayerWhoNeverPlayedBedwarsIsStillTagged() {
        JsonObject whole = new JsonParser().parse("{\"player\":{\"stats\":{\"Duels\":{\"wins\":3}}}}").getAsJsonObject();
        HPlayer player = HPlayer.fromApi(SNIPER, "Hans", whole);

        assertTrue(tagOf(player).endsWith("S"));
        assertEquals(Arrays.asList("TAG", "STAR"), new ArrayList<>(player.getGameStatsByKey(Gamemodes.BEDWARS).keySet()));
    }

    @Test
    void aPlayerWithoutAnyStatsIsStillTagged() {
        HPlayer player = HPlayer.withoutStats(SNIPER, "Hans");

        assertFalse(player.hasGameData(), "still a failed lookup");
        assertTrue(tagOf(player).endsWith("S"));
    }

    @Test
    void aTaggedPlayerWithoutStatsIsWorthAShout() {
        ShoutPlayer player = shout(HPlayer.withoutStats(SNIPER, "Hans"));

        assertFalse(player.isFailed());
        assertTrue(player.isFlagged());
        assertEquals(Collections.singleton(TagKind.SNIPER), player.getTagKinds());
        assertEquals("Hans TAG:S", player.describe());
        assertEquals("Hans Sniper", player.describeTag());
    }

    @Test
    void aPlayerReportedForTheTagIsNamedWithoutStats() {
        JsonObject whole = new JsonParser().parse("{\"player\":{\"stats\":{\"Bedwars\":{\"wins_bedwars\":3}}}}").getAsJsonObject();
        ShoutPlayer player = shout(HPlayer.fromApi(SNIPER, "Hans", whole));

        assertTrue(player.describe().contains("WLR:"), player.describe());
        assertEquals("Hans Sniper", player.describeTag());
    }

    @Test
    void theTagIsNamedAlsoWhenItsColumnIsHiddenAndThereIsNothingElse() {
        for (StatColumnLayout.Column column : ModConfig.getInstance().getStatColumns().getColumns(Gamemodes.BEDWARS)) {
            if ("TAG".equals(column.getKey())) {
                column.setEnabled(false);
            }
        }

        assertEquals("Hans TAG:S", shout(HPlayer.withoutStats(SNIPER, "Hans")).describe());
    }

    @Test
    void withoutStatsAndWithoutATagNothingIsKnown() {
        ShoutPlayer player = shout(HPlayer.withoutStats(CLEAN, "Hans"));

        assertTrue(player.isFailed());
        assertFalse(player.isTagPending());
    }

    @Test
    void onlyRealAccountsAreLookedUp() {
        assertNull(TagCell.lookUp(UUID.fromString("33333333-3333-2333-8333-333333333333"), "bot"));
    }
}
