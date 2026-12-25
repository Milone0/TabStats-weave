package tabstats.playerapi.api;

import tabstats.playerapi.exception.ApiRequestException;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import tabstats.playerapi.api.games.duels.Duels;
import tabstats.playerapi.api.stats.Stat;
import tabstats.playerapi.exception.BadJsonException;
import tabstats.playerapi.exception.NotCachedException;
import tabstats.playerapi.exception.PlayerNullException;
import tabstats.util.ChatColor;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BordicStatsAPITest {
    /** Trimmed from a real answer: bordic.xyz sends nulls for what it does not have. */
    private static final String ANSWER = "{\"success\":true,\"lastUpdated\":1797623349719,\"player\":{"
            + "\"uuid\":\"fe15273ac6604a6f95daee3f9458eeba\",\"displayname\":\"Manhal_IQ_\","
            + "\"newPackageRank\":\"MVP_PLUS\",\"userLanguage\":null,"
            + "\"stats\":{"
            + "\"Bedwars\":{\"final_kills_bedwars\":241571,\"final_deaths_bedwars\":11118,\"winstreak\":null},"
            + "\"Duels\":{\"kills\":14542,\"wins\":15805,\"losses\":4706,\"current_winstreak\":null}"
            + "},\"achievements\":{\"bedwars_level\":4456}}}";

    @Test
    void theAnswerIsShapedLikeHypixelsAndKnowsItsAge() throws Exception {
        JsonObject whole = BordicStatsAPI.toWholeObject(ANSWER);

        assertTrue(whole.get("success").getAsBoolean());
        assertEquals("Manhal_IQ_", whole.getAsJsonObject("player").get("displayname").getAsString());
        assertEquals(1797623349719L, whole.get(BordicStatsAPI.AS_OF).getAsLong());
    }

    @Test
    void nullsAreDroppedSoTheyReadAsMissing() throws Exception {
        JsonObject player = BordicStatsAPI.toWholeObject(ANSWER).getAsJsonObject("player");

        assertFalse(player.has("userLanguage"));
        JsonObject bedwars = player.getAsJsonObject("stats").getAsJsonObject("Bedwars");
        assertFalse(bedwars.has("winstreak"));
        assertEquals(241571, bedwars.get("final_kills_bedwars").getAsInt());
    }

    @Test
    void aMissingDateStillMarksTheStatsAsCached() throws Exception {
        JsonObject whole = BordicStatsAPI.toWholeObject("{\"success\":true,\"player\":{\"displayname\":\"x\"}}");

        assertTrue(whole.get(BordicStatsAPI.AS_OF).getAsLong() > 0L);
    }

    @Test
    void noPlayerMeansNotCached() {
        assertThrows(NotCachedException.class,
                () -> BordicStatsAPI.toWholeObject("{\"success\":false,\"cause\":\"No data found [uuid]\"}"));
        assertThrows(NotCachedException.class,
                () -> BordicStatsAPI.toWholeObject("{\"success\":true,\"player\":null}"));
        // Still a PlayerNullException, so code that only knows that one treats it as no data
        assertTrue(PlayerNullException.class.isAssignableFrom(NotCachedException.class));
    }

    @Test
    void cachedCurrentWinstreaksAreDroppedButBestOnesStay() throws Exception {
        String answer = "{\"success\":true,\"lastUpdated\":1,\"player\":{\"stats\":{"
                + "\"Bedwars\":{\"winstreak\":12,\"eight_two_winstreak\":5,\"wins_bedwars\":300},"
                + "\"Duels\":{\"current_winstreak\":7,\"current_sumo_winstreak\":3,"
                + "\"best_overall_winstreak\":40,\"wins\":900}"
                + "}}}";

        JsonObject stats = BordicStatsAPI.toWholeObject(answer).getAsJsonObject("player").getAsJsonObject("stats");
        JsonObject bedwars = stats.getAsJsonObject("Bedwars");
        JsonObject duels = stats.getAsJsonObject("Duels");

        assertFalse(bedwars.has("winstreak"));
        assertFalse(bedwars.has("eight_two_winstreak"));
        assertEquals(300, bedwars.get("wins_bedwars").getAsInt());
        assertFalse(duels.has("current_winstreak"));
        assertFalse(duels.has("current_sumo_winstreak"));
        assertEquals(40, duels.get("best_overall_winstreak").getAsInt());
    }

    @Test
    void aBatchAnswerIsReadPerPlayer() {
        String batch = "{"
                + "\"fe15273ac6604a6f95daee3f9458eeba\":" + ANSWER + ","
                + "\"24C182C6-716B-47C6-8F60-A1BE9045C449\":{\"success\":true,\"player\":{\"displayname\":\"gamerboy80\"}},"
                + "\"11111111111111111111111111111111\":{\"success\":false,\"cause\":\"No data found\"}"
                + "}";
        java.util.List<String> ids = java.util.Arrays.asList(
                "fe15273ac6604a6f95daee3f9458eeba",
                "24c182c6716b47c68f60a1be9045c449",
                "11111111111111111111111111111111",
                "22222222222222222222222222222222");

        java.util.Map<String, BordicBatcher.Outcome> results = BordicStatsAPI.parseBatch(batch, ids);

        assertEquals("Manhal_IQ_", results.get(ids.get(0)).whole.getAsJsonObject("player").get("displayname").getAsString());
        assertEquals(1797623349719L, results.get(ids.get(0)).whole.get(BordicStatsAPI.AS_OF).getAsLong());
        assertEquals("gamerboy80", results.get(ids.get(1)).whole.getAsJsonObject("player").get("displayname").getAsString(),
                "dashes and capitals in the key do not matter");
        assertTrue(results.get(ids.get(2)).error instanceof NotCachedException);
        assertTrue(results.get(ids.get(3)).error instanceof NotCachedException, "left out means not cached");
    }

    @Test
    void aBatchAnswerMayWrapThePlayersOrLeaveOutTheEnvelope() {
        String wrapped = "{\"success\":true,\"players\":{"
                + "\"aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa\":{\"displayname\":\"Bare\",\"stats\":{}}}}";

        BordicBatcher.Outcome outcome = BordicStatsAPI.parseBatch(wrapped,
                java.util.Collections.singletonList("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa")).get("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");

        assertEquals("Bare", outcome.whole.getAsJsonObject("player").get("displayname").getAsString());
        assertTrue(outcome.whole.get(BordicStatsAPI.AS_OF).getAsLong() > 0L);
    }

    @Test
    void aBrokenBatchAnswerFailsEveryone() {
        java.util.Map<String, BordicBatcher.Outcome> results = BordicStatsAPI.parseBatch("<html>challenge</html>",
                java.util.Arrays.asList("a", "b"));

        assertTrue(results.get("a").error instanceof BadJsonException);
        assertTrue(results.get("b").error instanceof BadJsonException);
    }

    @Test
    void garbageIsBadJson() {
        assertThrows(BadJsonException.class, () -> BordicStatsAPI.toWholeObject("<html>502 Bad Gateway</html>"));
        assertThrows(BadJsonException.class, () -> BordicStatsAPI.toWholeObject("[1,2]"));
    }

    @Test
    void duelsWithoutAWinstreakShowADashNotAZero() throws Exception {
        JsonObject player = BordicStatsAPI.toWholeObject(ANSWER).getAsJsonObject("player");

        Map<String, Stat> stats = new Duels(player).getStatsByKey();

        assertEquals("-", ChatColor.stripColor(((tabstats.playerapi.api.stats.StatString) stats.get("WS")).getValue()));
        assertEquals("-", ChatColor.stripColor(((tabstats.playerapi.api.stats.StatString) stats.get("BWS")).getValue()));
        assertEquals("15805", ChatColor.stripColor(((tabstats.playerapi.api.stats.StatString) stats.get("WINS")).getValue()));
    }

    @Test
    void anErrorForTheWholeBatchIsWorthAskingAgain() {
        java.util.List<String> ids = java.util.Arrays.asList("a", "b");
        for (String body : new String[]{"{\"success\":false,\"cause\":\"Internal error\"}", "{\"success\":false,\"players\":null}"}) {
            java.util.Map<String, BordicBatcher.Outcome> results = BordicStatsAPI.parseBatch(body, ids);
            for (String id : ids) {
                assertTrue(results.get(id).error instanceof ApiRequestException);
            }
        }
    }

    @Test
    void anOutagePausesInsteadOfUsingUpEveryonesAttempts() {
        try {
            for (int status : new int[]{502, 503, 504, 522}) {
                BordicStatsAPI.openGate();
                assertEquals(10_000L, BordicStatsAPI.pauseFor(new Http.Response(status, "")).getRetryAfterMs());
                assertTrue(BordicStatsAPI.millisUntilAllowed() > 0L);
            }

            BordicStatsAPI.openGate();
            for (int status : new int[]{200, 404, 500}) {
                assertNull(BordicStatsAPI.pauseFor(new Http.Response(status, "")));
            }
            assertEquals(0L, BordicStatsAPI.millisUntilAllowed());
        } finally {
            BordicStatsAPI.openGate();
        }
    }

    @Test
    void aShortPauseDoesNotEndALongOne() {
        try {
            BordicStatsAPI.refused();
            BordicStatsAPI.pause(1_000L, "throttled");
            assertTrue(BordicStatsAPI.millisUntilAllowed() > 200_000L);
        } finally {
            BordicStatsAPI.openGate();
        }
    }
}
