package tabstats.render;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TabScrollTest {
    private static final int UP = 120;
    private static final int DOWN = -120;

    private final TabScroll scroll = new TabScroll();

    /** Enough frames for any glide to arrive. */
    private void settle(int rows, int room) {
        for (int i = 0; i < 200; i++) {
            this.scroll.nextFrame(rows, room);
        }
    }

    private void assertWindow(int first, int end, int drawnEnd) {
        assertEquals(first, this.scroll.first());
        assertEquals(end, this.scroll.end());
        assertEquals(drawnEnd, this.scroll.drawnEnd());
    }

    @Test
    void aListThatFitsDoesNotScroll() {
        settle(8, 10);

        assertFalse(this.scroll.wheel(DOWN), "the wheel is left to the hotbar");
        assertFalse(this.scroll.overflows());
        assertWindow(0, 8, 8);
    }

    @Test
    void nothingScrollsBeforeTheFirstFrame() {
        assertFalse(this.scroll.wheel(DOWN));
    }

    @Test
    void aNotchMovesByOneRow() {
        settle(20, 10);
        assertTrue(this.scroll.wheel(DOWN));
        settle(20, 10);

        assertWindow(1, 11, 11);
        assertEquals(0.0f, this.scroll.fraction());
    }

    @Test
    void partWayBetweenTwoRowsOneMoreIsDrawn() {
        settle(20, 10);
        this.scroll.wheel(DOWN);
        this.scroll.nextFrame(20, 10);

        assertWindow(0, 10, 11);
        assertEquals(0.2f, this.scroll.fraction(), 0.001f);
    }

    @Test
    void stopsAtBothEnds() {
        settle(20, 10);
        this.scroll.wheel(UP);
        settle(20, 10);
        assertWindow(0, 10, 10);

        for (int i = 0; i < 50; i++) {
            this.scroll.wheel(DOWN);
        }
        settle(20, 10);
        assertWindow(10, 20, 20);
    }

    @Test
    void playersLeavingLeaveNoGapAtTheBottom() {
        settle(20, 10);
        for (int i = 0; i < 10; i++) {
            this.scroll.wheel(DOWN);
        }
        settle(20, 10);

        this.scroll.nextFrame(15, 10);
        assertWindow(5, 15, 15);
    }

    @Test
    void resetGoesBackToTheTop() {
        settle(20, 10);
        this.scroll.wheel(DOWN);
        settle(20, 10);

        this.scroll.reset();
        this.scroll.nextFrame(20, 10);
        assertWindow(0, 10, 10);
    }
}
