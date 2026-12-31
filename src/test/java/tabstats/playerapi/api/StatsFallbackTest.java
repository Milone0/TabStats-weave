package tabstats.playerapi.api;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import tabstats.config.StatsSource;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.ApiThrottleException;
import tabstats.playerapi.exception.BadJsonException;
import tabstats.playerapi.exception.KeyRejectedException;
import tabstats.playerapi.exception.NotCachedException;
import tabstats.playerapi.exception.PlayerCooldownException;
import tabstats.playerapi.exception.PlayerNullException;
import tabstats.playerapi.exception.UnreachableException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static tabstats.config.StatsSource.BORDIC;
import static tabstats.config.StatsSource.HYPIXEL;

class StatsFallbackTest {
    private static final UUID PLAYER = UUID.randomUUID();

    private long now = 1_000_000L;
    private final StatsFallback fallback = new StatsFallback(() -> this.now);
    /** What each source fails with; one without an entry answers. */
    private final Map<StatsSource, Exception> errors = new EnumMap<>(StatsSource.class);
    private final Map<StatsSource, JsonObject> answers = new EnumMap<>(StatsSource.class);
    private final List<StatsSource> asked = new ArrayList<>();

    StatsFallbackTest() {
        for (StatsSource source : StatsSource.values()) {
            this.answers.put(source, new JsonObject());
        }
    }

    private JsonObject fetch(StatsSource chosen) throws Exception {
        this.asked.clear();
        return this.fallback.fetch(PLAYER, chosen, (source, uuid) -> {
            this.asked.add(source);
            Exception error = this.errors.get(source);
            if (error instanceof PlayerNullException) {
                throw (PlayerNullException) error;
            }
            if (error instanceof ApiRequestException) {
                throw (ApiRequestException) error;
            }
            if (error instanceof BadJsonException) {
                throw (BadJsonException) error;
            }
            return this.answers.get(source);
        });
    }

    private void assertFails(Exception expected, StatsSource chosen) {
        assertSame(expected, assertThrows(Exception.class, () -> fetch(chosen)));
    }

    private static StatsSource otherThan(StatsSource source) {
        return source == BORDIC ? HYPIXEL : BORDIC;
    }

    @Test
    void theOtherSourceIsLeftAloneWhileTheChosenOneAnswers() throws Exception {
        for (StatsSource chosen : StatsSource.values()) {
            assertSame(this.answers.get(chosen), fetch(chosen));
            assertEquals(Collections.singletonList(chosen), this.asked);
        }
    }

    @Test
    void anyOutageFallsBackInBothDirections() throws Exception {
        for (StatsSource chosen : StatsSource.values()) {
            for (Exception error : Arrays.asList(new ApiThrottleException(false, 5_000L),
                    new ApiRequestException("HTTP 500"), new BadJsonException())) {
                this.errors.clear();
                this.errors.put(chosen, error);
                assertSame(this.answers.get(otherThan(chosen)), fetch(chosen));

                this.errors.clear();
                assertSame(this.answers.get(chosen), fetch(chosen), "back as soon as it answers");
            }
        }
    }

    @Test
    void aSourceThatCannotBeReachedGoesSecondForAWhile() throws Exception {
        for (StatsSource chosen : StatsSource.values()) {
            StatsSource other = otherThan(chosen);
            this.errors.clear();
            this.errors.put(chosen, new UnreachableException("timeout"));
            assertSame(this.answers.get(other), fetch(chosen));
            assertEquals(Arrays.asList(chosen, other), this.asked);

            fetch(chosen);
            assertEquals(Collections.singletonList(other), this.asked, "no second timeout");

            this.errors.clear();
            this.now += StatsFallback.DETOUR_MS;
            assertSame(this.answers.get(chosen), fetch(chosen));
            assertEquals(Collections.singletonList(chosen), this.asked);
        }
    }

    @Test
    void whenTheDetourFailsThePlayerWaitsForTheChosenSource() throws Exception {
        this.errors.put(HYPIXEL, new UnreachableException("timeout"));
        fetch(HYPIXEL);

        this.now += 10_000L;
        for (Exception error : Arrays.asList(new NotCachedException(), new BadJsonException(),
                new ApiThrottleException(false, 300_000L))) {
            this.errors.put(BORDIC, error);
            assertEquals(StatsFallback.DETOUR_MS - 10_000L,
                    assertThrows(ApiThrottleException.class, () -> fetch(HYPIXEL)).getRetryAfterMs());
            assertEquals(Collections.singletonList(BORDIC), this.asked);
        }
    }

    @Test
    void aRejectedKeyOnTheDetourLeavesItToBordic() throws Exception {
        this.errors.put(BORDIC, new UnreachableException("timeout"));
        fetch(BORDIC);

        this.errors.put(HYPIXEL, new KeyRejectedException());
        assertThrows(ApiThrottleException.class, () -> fetch(BORDIC));
    }

    @Test
    void anUnreachableSourceDoesNotHoldUpAPausedOne() {
        this.errors.put(BORDIC, new ApiThrottleException(false, 10_000L));
        this.errors.put(HYPIXEL, new UnreachableException("timeout"));
        assertThrows(ApiThrottleException.class, () -> fetch(BORDIC));
        assertEquals(Arrays.asList(BORDIC, HYPIXEL), this.asked);

        assertThrows(ApiThrottleException.class, () -> fetch(BORDIC));
        assertEquals(Collections.singletonList(BORDIC), this.asked);
    }

    @Test
    void aPlayerBordicDoesNotKnowCostsNoRequestOfTheKey() {
        Exception notCached = new NotCachedException();
        this.errors.put(BORDIC, notCached);

        assertFails(notCached, BORDIC);
        assertEquals(Collections.singletonList(BORDIC), this.asked);
    }

    @Test
    void hypixelsOwnAnswersAreFinal() {
        for (Exception answer : Arrays.asList(new PlayerNullException(), new PlayerCooldownException(60_000L))) {
            this.errors.put(HYPIXEL, answer);
            assertFails(answer, HYPIXEL);
            assertEquals(Collections.singletonList(HYPIXEL), this.asked);
        }
    }

    @Test
    void anUnknownPlayerIsReportedWhenHypixelStandsInForBordic() {
        Exception unknown = new PlayerNullException();
        this.errors.put(BORDIC, new ApiThrottleException(false, 300_000L));
        this.errors.put(HYPIXEL, unknown);

        assertFails(unknown, BORDIC);
    }

    @Test
    void aPlayerMissingFromTheCacheIsAskedForAgainOnceHypixelIsBack() {
        Exception throttle = new ApiThrottleException(false, 10_000L);
        this.errors.put(HYPIXEL, throttle);
        this.errors.put(BORDIC, new NotCachedException());

        assertFails(throttle, HYPIXEL);
    }

    @Test
    void whenBothArePausedTheShorterWaitCounts() {
        this.errors.put(BORDIC, new ApiThrottleException(false, 300_000L));
        this.errors.put(HYPIXEL, new PlayerCooldownException(60_000L));
        assertEquals(60_000L, assertThrows(ApiThrottleException.class, () -> fetch(BORDIC)).getRetryAfterMs());

        Exception throttle = new ApiThrottleException(false, 10_000L);
        this.errors.put(BORDIC, throttle);
        assertFails(throttle, BORDIC);
    }

    @Test
    void aRejectedKeyLeavesItToBordic() {
        Exception notCached = new NotCachedException();
        this.errors.put(HYPIXEL, new KeyRejectedException());
        this.errors.put(BORDIC, notCached);
        assertFails(notCached, HYPIXEL);

        Exception throttle = new ApiThrottleException(false, 10_000L);
        this.errors.put(BORDIC, throttle);
        assertFails(throttle, BORDIC);
    }

    @Test
    void withBothUnreachableTheChosenOneIsAskedFirst() {
        Exception timeout = new UnreachableException("timeout");
        this.errors.put(BORDIC, timeout);
        this.errors.put(HYPIXEL, new UnreachableException("timeout too"));

        assertFails(timeout, BORDIC);
        assertEquals(Arrays.asList(BORDIC, HYPIXEL), this.asked);
        assertFails(timeout, BORDIC);
        assertEquals(Collections.singletonList(BORDIC), this.asked);
    }
}
