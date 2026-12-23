package tabstats.playerapi.api;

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
        JsonObject whole = HypixelAPI.interpret(200, 250L, 300_000L, NONE,
                json("{\"success\":true,\"player\":{\"displayname\":\"Someone\"}}"));

        assertNotNull(whole);
        assertEquals(0L, HypixelAPI.millisUntilAllowed());
    }

    @Test
    void aThrottleAsAnErrorPagePausesEveryRequest() {
        ApiThrottleException ex = assertThrows(ApiThrottleException.class,
                () -> HypixelAPI.interpret(429, NONE, NONE, NONE, null));

        assertTrue(ex.getRetryAfterMs() > 0L);
        assertTrue(HypixelAPI.millisUntilAllowed() > 0L, "the gate is closed for everyone");
    }

    @Test
    void aThrottleAsAnErrorPageWaitsAsLongAsRetryAfterSays() {
        ApiThrottleException ex = assertThrows(ApiThrottleException.class,
                () -> HypixelAPI.interpret(429, NONE, NONE, 45_000L, null));

        assertEquals(45_000L, ex.getRetryAfterMs());
    }

    @Test
    void anErrorPage429WithRequestsLeftIsAboutThatOnePlayer() {
        assertThrows(PlayerCooldownException.class, () -> HypixelAPI.interpret(429, 100L, 200_000L, NONE, null));
        assertEquals(0L, HypixelAPI.millisUntilAllowed(), "everyone else is still asked for");
    }

    @Test
    void anOutagePausesEveryRequest() {
        ApiThrottleException ex = assertThrows(ApiThrottleException.class,
                () -> HypixelAPI.interpret(503, NONE, NONE, NONE, null));

        assertTrue(ex.getRetryAfterMs() > 0L);
        assertTrue(HypixelAPI.millisUntilAllowed() > 0L);
    }

    @Test
    void aForbiddenErrorPageIsNoRejectedKey() {
        // A proxy's 403 page must not switch the stats source away from Hypixel
        assertThrows(BadJsonException.class, () -> HypixelAPI.interpret(403, NONE, NONE, NONE, null));
        assertEquals(0L, HypixelAPI.millisUntilAllowed());
    }

    @Test
    void theKeyCheckTakesOnlyHypixelsOwn403ForARejectedKey() {
        assertEquals(KeyCheck.INVALID, HypixelAPI.keyCheckOf(
                new Http.Response(403, "{\"success\":false,\"cause\":\"Invalid API key\"}")));
        assertEquals(KeyCheck.UNREACHABLE, HypixelAPI.keyCheckOf(new Http.Response(403, "<html>Forbidden</html>")));
        assertEquals(KeyCheck.UNREACHABLE, HypixelAPI.keyCheckOf(new Http.Response(403, "")));
        assertEquals(KeyCheck.VALID, HypixelAPI.keyCheckOf(new Http.Response(429, "")));
    }

    @Test
    void aRejectedKeyIsToldApart() throws Exception {
        assertNull(HypixelAPI.interpret(403, NONE, NONE, NONE,
                json("{\"success\":false,\"cause\":\"Invalid API key\"}")));
    }

    @Test
    void aSuccessfulStatusWithoutJsonIsABadAnswer() {
        assertThrows(BadJsonException.class, () -> HypixelAPI.interpret(200, NONE, NONE, NONE, null));
        assertEquals(0L, HypixelAPI.millisUntilAllowed());
    }

    @Test
    void aThrottleInJsonStillWaitsForTheReset() {
        ApiThrottleException ex = assertThrows(ApiThrottleException.class, () -> HypixelAPI.interpret(429, 0L, 20_000L, NONE,
                json("{\"success\":false,\"cause\":\"Key throttle\",\"throttle\":true}")));

        assertEquals(20_000L, ex.getRetryAfterMs());
    }

    @Test
    void anotherFailureInJsonIsAPlainRequestError() {
        ApiRequestException ex = assertThrows(ApiRequestException.class, () -> HypixelAPI.interpret(400, NONE, NONE, NONE,
                json("{\"success\":false,\"cause\":\"Malformed UUID\"}")));

        assertEquals("Malformed UUID", ex.getMessage());
        assertEquals(0L, HypixelAPI.millisUntilAllowed());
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
}
