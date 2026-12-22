package tabstats.util;

import org.junit.jupiter.api.Test;
import tabstats.util.ObsidianWatch.Candidate;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ObsidianWatchTest {
    private static final List<Candidate> RED = Collections.singletonList(new Candidate("Red", 3, true));
    private static final List<Candidate> NOBODY = Collections.emptyList();

    private final ObsidianWatch watch = new ObsidianWatch();

    private String placed(Object position, List<Candidate> candidates, long now) {
        return this.watch.placed(position, candidates, "Blue", now);
    }

    @Test
    void whoeverHoldsObsidianPlacedIt() {
        assertEquals("Red", placed("a", Arrays.asList(new Candidate("Green", 1, false), new Candidate("Red", 5, true)), 0));
    }

    @Test
    void otherwiseTheNearestDid() {
        assertEquals("Green", placed("a", Arrays.asList(new Candidate("Red", 5, false), new Candidate("Green", 2, false)), 0));
    }

    @Test
    void someoneOutOfReachDidNot() {
        assertEquals(ObsidianWatch.UNKNOWN, placed("a", Collections.singletonList(new Candidate("Red", 20, true)), 0));
    }

    @Test
    void theOwnTeamIsNoNews() {
        assertNull(placed("a", Collections.singletonList(new Candidate("Blue", 2, true)), 0));
    }

    @Test
    void coveringABedIsOneMessagePerTeam() {
        assertEquals("Red", placed("a", RED, 0));
        assertNull(placed("b", RED, 20_000));
        assertNull(placed("c", RED, 45_000), "still at it");
        assertNull(placed("d", NOBODY, 46_000), "most likely Red as well");
        assertEquals("Green", placed("e", Collections.singletonList(new Candidate("Green", 2, true)), 47_000));
        assertEquals("Red", placed("f", RED, 45_000 + ObsidianWatch.QUIET_MS));
    }

    @Test
    void aBlockTheServerRepeatsIsNotANewOne() {
        assertEquals("Red", placed("a", RED, 0));
        assertNull(placed("a", RED, 100_000));
        this.watch.reset();
        assertEquals("Red", placed("a", RED, 100_000));
    }
}
