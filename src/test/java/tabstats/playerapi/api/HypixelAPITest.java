package tabstats.playerapi.api;

import tabstats.config.TestConfig;
import tabstats.config.StatsSource;
import tabstats.config.ModConfig;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.Path;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.ApiThrottleException;
import tabstats.playerapi.exception.BadJsonException;
import tabstats.playerapi.exception.PlayerCooldownException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HypixelAPITest {
    private static final long NONE = -1L;
    private static final String KEY = "key";
    private static final String OTHER_KEY = "other-key";
    private static final String KEY_THROTTLE = "{\"success\":false,\"cause\":\"Key throttle\",\"throttle\":true}";

    /** The shape of an error of Cloudflare's own, which it sends to clients that accept JSON. */
    private static final String CLOUDFLARE = "{\"type\":\"https://developers.cloudflare.com/\",\"title\":\"Error\","
            + "\"status\":522,\"cloudflare_error\":true,\"retryable\":true,\"retry_after\":120}";

    private static JsonObject interpret(int status, long remaining, long resetMs, long retryAfterMs, JsonObject obj)
            throws Exception {
        return HypixelAPI.interpret(KEY, status, remaining, resetMs, retryAfterMs, obj);
    }

    private static JsonObject json(String text) {
        return new JsonParser().parse(text).getAsJsonObject();
    }

    @BeforeEach
    @AfterEach
    void openGate() {
        HypixelAPI.openGate();
    }

    @Test
    void aPlayerComesBackWhole() throws Exception {
        JsonObject whole = interpret(200, 250L, 300_000L, NONE,
                json("{\"success\":true,\"player\":{\"displayname\":\"Someone\"}}"));

        assertNotNull(whole);
        assertEquals(0L, HypixelAPI.millisUntilAllowed(KEY));
    }

    @Test
    void aThrottleAsAnErrorPagePausesEveryRequest() {
        ApiThrottleException ex = assertThrows(ApiThrottleException.class,
                () -> interpret(429, NONE, NONE, NONE, null));

        assertTrue(ex.getRetryAfterMs() > 0L);
        assertTrue(HypixelAPI.millisUntilAllowed(KEY) > 0L, "the gate is closed for everyone");
    }

    @Test
    void aThrottleAsAnErrorPageWaitsAsLongAsRetryAfterSays() {
        ApiThrottleException ex = assertThrows(ApiThrottleException.class,
                () -> interpret(429, NONE, NONE, 45_000L, null));

        assertEquals(45_000L, ex.getRetryAfterMs());
    }

    @Test
    void anErrorPage429WithRequestsLeftIsAboutThatOnePlayer() {
        assertThrows(PlayerCooldownException.class, () -> interpret(429, 100L, 200_000L, NONE, null));
        assertEquals(0L, HypixelAPI.millisUntilAllowed(KEY), "everyone else is still asked for");
    }

    @Test
    void anOutagePausesEveryRequest() {
        ApiThrottleException ex = assertThrows(ApiThrottleException.class,
                () -> interpret(503, NONE, NONE, NONE, null));

        assertTrue(ex.getRetryAfterMs() > 0L);
        assertTrue(HypixelAPI.millisUntilAllowed(KEY) > 0L);
    }

    @Test
    void aForbiddenErrorPageIsNoRejectedKey() {
        // A proxy's 403 page must not switch the stats source away from Hypixel
        assertThrows(BadJsonException.class, () -> interpret(403, NONE, NONE, NONE, null));
        assertEquals(0L, HypixelAPI.millisUntilAllowed(KEY));
    }

    @Test
    void theKeyCheckTakesOnlyHypixelsOwn403ForARejectedKey() {
        assertEquals(KeyCheck.INVALID, HypixelAPI.keyCheckOf(
                new Http.Response(403, "{\"success\":false,\"cause\":\"Invalid API key\"}")));
        assertEquals(KeyCheck.UNREACHABLE, HypixelAPI.keyCheckOf(new Http.Response(403, "<html>Forbidden</html>")));
        assertEquals(KeyCheck.UNREACHABLE, HypixelAPI.keyCheckOf(new Http.Response(403, "")));
        assertEquals(KeyCheck.UNREACHABLE, HypixelAPI.keyCheckOf(new Http.Response(403, CLOUDFLARE)));
    }

    @Test
    void theKeyCheckTakesOnlyHypixelsOwn429ForAKnownKey() {
        assertEquals(KeyCheck.VALID, HypixelAPI.keyCheckOf(new Http.Response(429, KEY_THROTTLE)));
        assertEquals(KeyCheck.UNREACHABLE, HypixelAPI.keyCheckOf(new Http.Response(429, "")));
        assertEquals(KeyCheck.UNREACHABLE, HypixelAPI.keyCheckOf(new Http.Response(429, CLOUDFLARE)));
    }

    @Test
    void anErrorOfCloudflareInJsonIsAnErrorPageAsWell() {
        assertThrows(BadJsonException.class, () -> interpret(403, NONE, NONE, NONE, json(CLOUDFLARE)));
        assertEquals(0L, HypixelAPI.millisUntilAllowed(KEY));

        ApiThrottleException ex = assertThrows(ApiThrottleException.class,
                () -> interpret(522, NONE, NONE, 120_000L, json(CLOUDFLARE)));
        assertEquals(120_000L, ex.getRetryAfterMs());
        assertTrue(HypixelAPI.millisUntilAllowed(OTHER_KEY) > 0L, "an outage holds up every key");
    }

    @Test
    void aRejectedKeyIsToldApart() throws Exception {
        assertNull(interpret(403, NONE, NONE, NONE,
                json("{\"success\":false,\"cause\":\"Invalid API key\"}")));
    }

    @Test
    void aSuccessfulStatusWithoutJsonIsABadAnswer() {
        assertThrows(BadJsonException.class, () -> interpret(200, NONE, NONE, NONE, null));
        assertEquals(0L, HypixelAPI.millisUntilAllowed(KEY));
    }

    @Test
    void aThrottleInJsonStillWaitsForTheReset() {
        ApiThrottleException ex = assertThrows(ApiThrottleException.class, () -> interpret(429, 0L, 20_000L, NONE,
                json("{\"success\":false,\"cause\":\"Key throttle\",\"throttle\":true}")));

        assertEquals(20_000L, ex.getRetryAfterMs());
    }

    @Test
    void anotherFailureInJsonIsAPlainRequestError() {
        ApiRequestException ex = assertThrows(ApiRequestException.class, () -> interpret(400, NONE, NONE, NONE,
                json("{\"success\":false,\"cause\":\"Malformed UUID\"}")));

        assertEquals("Malformed UUID", ex.getMessage());
        assertEquals(0L, HypixelAPI.millisUntilAllowed(KEY));
    }

    @Test
    void aPlayerJustHandedOutIsNotAskedForAgainForAMinute() {
        java.util.UUID player = java.util.UUID.randomUUID();
        long then = 1_000_000L;
        assertEquals(0L, HypixelAPI.cooldownLeft(player, then));

        HypixelAPI.startCooldown(player, then);

        assertEquals(HypixelAPI.PLAYER_COOLDOWN_MS, HypixelAPI.cooldownLeft(player, then));
        assertEquals(1L, HypixelAPI.cooldownLeft(player, then + HypixelAPI.PLAYER_COOLDOWN_MS - 1L));
        assertEquals(0L, HypixelAPI.cooldownLeft(player, then + HypixelAPI.PLAYER_COOLDOWN_MS));
        assertEquals(0L, HypixelAPI.cooldownLeft(java.util.UUID.randomUUID(), then), "nobody else has to wait");
    }

    @Test
    void aThrottledKeyDoesNotHoldUpAnotherOne() {
        assertThrows(ApiThrottleException.class, () -> interpret(429, 0L, 240_000L, NONE, json(KEY_THROTTLE)));

        assertTrue(HypixelAPI.millisUntilAllowed(KEY) > 200_000L);
        assertEquals(0L, HypixelAPI.millisUntilAllowed(OTHER_KEY));
    }

    @Test
    void aUsedUpWindowIsThatOfTheKey() throws Exception {
        interpret(200, 0L, 240_000L, NONE, json("{\"success\":true,\"player\":{}}"));

        assertTrue(HypixelAPI.millisUntilAllowed(KEY) > 0L);
        assertEquals(0L, HypixelAPI.millisUntilAllowed(OTHER_KEY));
    }

    @Test
    void aGlobalThrottleAndAnOutageHoldUpEveryKey() {
        assertThrows(ApiThrottleException.class, () -> interpret(429, NONE, NONE, NONE,
                json("{\"success\":false,\"throttle\":true,\"global\":true}")));
        assertTrue(HypixelAPI.millisUntilAllowed(OTHER_KEY) > 0L);

        HypixelAPI.openGate();
        assertThrows(ApiThrottleException.class, () -> interpret(503, NONE, NONE, NONE, null));
        assertTrue(HypixelAPI.millisUntilAllowed(OTHER_KEY) > 0L);
    }

    @Test
    void aLaterShorterThrottleDoesNotShortenThePause() {
        assertThrows(ApiThrottleException.class, () -> interpret(429, 0L, 240_000L, NONE, json(KEY_THROTTLE)));
        assertThrows(ApiThrottleException.class, () -> interpret(429, 0L, 5_000L, NONE, json(KEY_THROTTLE)));

        assertTrue(HypixelAPI.millisUntilAllowed(KEY) > 200_000L);
    }

    @Test
    void aLateRejectionOfAnOldKeyLeavesTheNewOneAlone(@TempDir Path folder) {
        try (TestConfig ignored = new TestConfig(folder.resolve("config.json").toFile())) {
            ModConfig config = ModConfig.getInstance();
            config.setApiKey("new-key");
            config.setStatsSource(StatsSource.HYPIXEL);

            HypixelAPI.dropRejectedKey("old-key");
            assertEquals(StatsSource.HYPIXEL, config.getStatsSource());

            HypixelAPI.dropRejectedKey("new-key");
            assertEquals(StatsSource.BORDIC, config.getStatsSource());

            HypixelAPI.dropRejectedKey("new-key");
            assertEquals("new-key", config.getApiKey(), "the key stays, for another check");
        }
    }
}
