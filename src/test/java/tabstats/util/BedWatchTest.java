package tabstats.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BedWatchTest {
    private static final long START = 1_000_000L;

    private final BedWatch<String> watch = new BedWatch<>();
    private int searches;

    private String update(long now, String nearest) {
        return this.watch.update(now, () -> {
            this.searches++;
            return nearest;
        }, bed -> false);
    }

    @Test
    void theBedFoundAtTheStartIsKeptWhereverThePlayerGoes() {
        assertEquals("own", update(START, "own"));
        assertEquals("own", update(START + 300_000L, "enemy"));
        assertEquals(1, this.searches);
    }

    @Test
    void theSearchWaitsForTheChunksButNotForEver() {
        assertNull(update(START, null));
        assertNull(update(START + 200L, "own"), "once a second is enough");
        assertEquals("own", update(START + BedWatch.SEARCH_EVERY_MS, "own"));

        this.watch.reset();
        assertNull(update(START, null));
        assertNull(update(START + BedWatch.SEARCH_FOR_MS + 1L, "enemy"));
        assertNull(update(START + BedWatch.SEARCH_FOR_MS + 5_000L, "enemy"));
    }

    @Test
    void aBrokenBedIsNotReplacedByAnotherUntilTheNextGame() {
        update(START, "own");
        assertNull(this.watch.update(START + 1_000L, () -> "enemy", bed -> true));
        assertNull(update(START + 2_000L, "enemy"));

        this.watch.reset();
        assertEquals("next", update(START + 3_000L, "next"));
    }

    @Test
    void afterTheStartWasMissedNoBedIsLookedFor() {
        BedWatch<String> watch = new BedWatch<>();
        watch.missed();
        assertNull(watch.update(0L, () -> "somebody's", bed -> false));
        watch.reset();
        assertEquals("own", watch.update(0L, () -> "own", bed -> false));
        watch.missed();
        assertEquals("own", watch.update(10L, () -> "other", bed -> false), "found before the mod was off");
    }

    @Test
    void aBedNotFoundInTimeIsLookedForAgainAtTheNextRespawn() {
        assertNull(update(START, null));
        assertNull(update(START + BedWatch.SEARCH_FOR_MS + 1L, "enemy"));

        this.watch.respawned();
        assertEquals("own", update(START + 60_000L, "own"));
        this.watch.respawned();
        assertEquals("own", update(START + 90_000L, "enemy"), "one that is known stays");
    }

    @Test
    void aRespawnAlsoMakesUpForAMissedStartButNotForABrokenBed() {
        this.watch.missed();
        this.watch.respawned();
        assertEquals("own", update(START, "own"));

        assertNull(this.watch.update(START + 1_000L, () -> "enemy", bed -> true));
        this.watch.respawned();
        assertNull(update(START + 2_000L, "enemy"));
    }
}
