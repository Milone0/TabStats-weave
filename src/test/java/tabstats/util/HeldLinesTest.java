package tabstats.util;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.stream.Collectors;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HeldLinesTest {
    private final HeldLines held = new HeldLines();

    private static String texts(List<HeldLines.Line> lines) {
        return lines.stream().map(line -> line.text + "@" + line.at).collect(Collectors.joining(" "));
    }

    @Test
    void linesComeOutOnceInOrderWithTheirTime() {
        this.held.hold("a", 1, 1_000L);
        this.held.hold("b", 1, 1_010L);
        assertEquals("a@1000 b@1010", texts(this.held.take(1, 1_500L)));
        assertTrue(this.held.take(1, 1_500L).isEmpty());
    }

    @Test
    void linesOfAnotherWorldOrFromLongAgoAreDropped() {
        this.held.hold("a", 1, 1_000L);
        assertTrue(this.held.take(2, 1_100L).isEmpty());
        this.held.hold("b", 2, 2_000L);
        this.held.hold("c", 2, 6_000L);
        assertEquals("c@6000", texts(this.held.take(2, 2_001L + HeldLines.MAX_AGE_MS)));
    }

    /** A duel logged on 2026-12-27: the sidebar was gone while the start banner came, and nothing was counted. */
    @Test
    void aDuelCountsWhoseStartCameWithoutTheSidebar() {
        DuelsSession stats = new DuelsSession(0L, (result, count, at) -> { });
        String[] start = {SessionLines.BAR, "Sumo Duel", "Eliminate your opponents!", "Opponent: [VIP] Hans", SessionLines.BAR};
        for (String line : start) {
            this.held.hold(line, 1, 1_000L);
        }
        for (HeldLines.Line line : this.held.take(1, 1_400L)) {
            stats.offer(line.text, "Me", line.at);
        }
        SessionLines.feed(stats, 9_000L, "Me was killed by Hans.", "[VIP+] Me   [VIP] Hans WINNER!");
        SessionLines.assertCounts(stats.getCounts(), 0, 1, 0, 1);
    }
}
