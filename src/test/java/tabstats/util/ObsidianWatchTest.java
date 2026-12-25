package tabstats.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class ObsidianWatchTest {
    private final ObsidianWatch<String> watch = new ObsidianWatch<>();

    private void saw(String position, boolean obsidian) {
        this.watch.saw("bed", position, obsidian, false);
    }

    private String report(String team) {
        return this.watch.report("bed", team, "Blue");
    }

    @Test
    void aBedIsReportedOnceWhileItsObsidianStands() {
        saw("a", false);
        assertNull(report("Red"));
        saw("a", true);
        assertEquals("Red", report("Red"));
        saw("b", true);
        assertNull(report("Red"));
        saw("a", false);
        assertNull(report("Red"), "b still stands");
    }

    @Test
    void obsidianThatWasGoneIsNewsAgain() {
        saw("a", true);
        report("Red");
        saw("a", false);
        assertNull(report("Red"));
        saw("a", true);
        assertEquals("Red", report("Red"));
    }

    @Test
    void anUnknownTeamIsReportedAgainOnceFoundOut() {
        saw("a", true);
        assertEquals(ObsidianWatch.UNKNOWN, report(null));
        assertNull(report(null));
        assertEquals("Red", report("Red"));
        assertNull(report(null));
        assertNull(report("Red"));
    }

    @Test
    void theOwnTeamIsNotReported() {
        saw("a", true);
        assertNull(report("Blue"));
    }

    @Test
    void obsidianOfTheMapDoesNotCount() {
        this.watch.saw("bed", "a", true, true);
        saw("a", true);
        assertNull(report("Red"));
        saw("b", true);
        assertEquals("Red", report("Red"));
    }

    @Test
    void bedsAreReportedOnTheirOwn() {
        saw("a", true);
        assertEquals("Red", report("Red"));
        this.watch.saw("other", "b", true, false);
        assertEquals("Green", this.watch.report("other", "Green", "Blue"));
    }
}
