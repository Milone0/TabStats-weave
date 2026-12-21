package tabstats.playerapi.api;

import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import tabstats.playerapi.exception.ApiRequestException;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BordicOneByOneTest {
    private static final List<String> IDS = Arrays.asList("a", "b", "c", "d", "e");

    @Test
    void everyoneIsAskedForWhenBordicAnswersQuickly() {
        AtomicLong clock = new AtomicLong(System.currentTimeMillis());
        List<String> fetched = new ArrayList<>();

        Map<String, BordicBatcher.Outcome> results = BordicStatsAPI.sendOneByOne(IDS, id -> {
            fetched.add(id);
            clock.addAndGet(300L);
            return BordicBatcher.Outcome.ok(new JsonObject());
        }, clock::get);

        assertEquals(IDS, fetched);
        for (String id : IDS) {
            assertNull(results.get(id).error);
        }
    }

    @Test
    void aSlowBordicLeavesTheRestForLaterInsteadOfOutlastingTheAskers() {
        AtomicLong clock = new AtomicLong(System.currentTimeMillis());
        List<String> fetched = new ArrayList<>();

        // Every request takes 8 s: three fit into the budget, the last two do not
        Map<String, BordicBatcher.Outcome> results = BordicStatsAPI.sendOneByOne(IDS, id -> {
            fetched.add(id);
            clock.addAndGet(8_000L);
            return BordicBatcher.Outcome.ok(new JsonObject());
        }, clock::get);

        assertEquals(Arrays.asList("a", "b", "c"), fetched);
        assertEquals(IDS.size(), results.size(), "everyone still hears back");
        assertNotNull(results.get("c").whole);
        assertTrue(results.get("d").error instanceof ApiRequestException);
        assertTrue(results.get("e").error instanceof ApiRequestException);
    }

    @Test
    void aTurnedDownBatchIsTriedAgainAfterAWhile() {
        long then = 1_000L;
        BordicStatsAPI.turnedDownBatch(then);

        assertTrue(BordicStatsAPI.asksOneByOne(then + 1L));
        assertTrue(BordicStatsAPI.asksOneByOne(then + BordicStatsAPI.ONE_BY_ONE_MS - 1L));
        assertFalse(BordicStatsAPI.asksOneByOne(then + BordicStatsAPI.ONE_BY_ONE_MS));
    }
}
