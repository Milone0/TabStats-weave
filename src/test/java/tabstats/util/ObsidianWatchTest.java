package tabstats.util;

import org.junit.jupiter.api.Test;
import tabstats.util.ObsidianWatch.Candidate;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ObsidianWatchTest {
    private static final List<Candidate> RED = Collections.singletonList(new Candidate("Red", 3, true));
    private static final List<Candidate> NOBODY = Collections.emptyList();

    private final ObsidianWatch watch = new ObsidianWatch();

    private String placed(List<Candidate> candidates, long now) {
        return this.watch.placed(candidates, "Blue", now);
    }

    @Test
    void whoeverHoldsObsidianPlacedIt() {
        assertEquals("Red", placed(Arrays.asList(new Candidate("Green", 1, false), new Candidate("Red", 5, true)), 0));
    }

    @Test
    void otherwiseTheNearestDid() {
        assertEquals("Green", placed(Arrays.asList(new Candidate("Red", 5, false), new Candidate("Green", 2, false)), 0));
    }

    @Test
    void someoneOutOfReachDidNot() {
        assertEquals(ObsidianWatch.UNKNOWN, placed(Collections.singletonList(new Candidate("Red", 20, true)), 0));
    }

    @Test
    void theOwnTeamIsNoNews() {
        assertNull(placed(Collections.singletonList(new Candidate("Blue", 2, true)), 0));
    }

    @Test
    void coveringABedIsOneMessagePerTeam() {
        assertEquals("Red", placed(RED, 0));
        assertNull(placed(RED, 20_000));
        assertNull(placed(RED, 45_000), "still at it");
        assertNull(placed(NOBODY, 46_000), "most likely Red as well");
        assertEquals("Green", placed(Collections.singletonList(new Candidate("Green", 2, true)), 47_000));
        assertEquals("Red", placed(RED, 45_000 + ObsidianWatch.QUIET_MS));
    }

    @Test
    void aNewGameStartsOver() {
        assertEquals("Red", placed(RED, 0));
        this.watch.reset();
        assertEquals("Red", placed(RED, 1_000));
    }

    @Test
    void aBlockTheServerRepeatsIsNotANewOne() {
        assertTrue(this.watch.changed("a", true));
        assertFalse(this.watch.changed("a", true));
    }

    @Test
    void aBlockBrokenAndPlacedAgainIsNew() {
        assertTrue(this.watch.changed("a", true));
        assertFalse(this.watch.changed("a", false));
        assertTrue(this.watch.changed("a", true));
    }

    @Test
    void anotherWorldHasOtherBlocks() {
        assertTrue(this.watch.changed("a", true));
        this.watch.forgetBlocks();
        assertTrue(this.watch.changed("a", true));
    }

    @Test
    void aBlockPlacedAgainWhereNobodyWasLookingIsNews() {
        assertTrue(this.watch.changed("here", true));
        assertTrue(this.watch.changed("there", true));
        this.watch.forgetBlocks("here"::equals);
        assertTrue(this.watch.changed("here", true));
        assertFalse(this.watch.changed("there", true));
    }
}
