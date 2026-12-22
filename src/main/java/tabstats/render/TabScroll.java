package tabstats.render;

/**
 * Which rows of the tab list are on screen when not all of them fit. Scrolling glides: the wheel
 * moves a target, and every frame the list gets a part of the way closer to it.
 */
final class TabScroll {
    /** How much of the way to the target each frame covers. */
    private static final float SPEED = 0.2f;

    /** How far the list is scrolled down, in rows. */
    private float offset;
    private float target;
    private int rows;
    private int room;

    /**
     * Moves the list on by one frame.
     *
     * @param rows how many rows the list has
     * @param room how many of them fit on screen, at least 1
     */
    void nextFrame(int rows, int room) {
        this.rows = rows;
        this.room = room;

        this.target = clamp(this.target, 0.0f, maxOffset());
        /*
         * Also from above: when players leave, or fewer fit, a list scrolled to the bottom would
         * otherwise slide past its last row and leave a gap until the animation caught up.
         */
        this.offset = clamp(this.offset, 0.0f, maxOffset());

        float delta = this.target - this.offset;
        this.offset += delta * SPEED;
        // Snap to the target when very close, or the last bit of the way would never end
        if (Math.abs(delta) < 0.01f) {
            this.offset = this.target;
        }
    }

    /**
     * Scrolls by one row per wheel notch.
     *
     * @param wheelDelta positive to scroll up, negative to scroll down
     * @return false when every row fits, so there is nothing to scroll
     */
    boolean wheel(int wheelDelta) {
        if (!overflows()) {
            return false;
        }

        this.target = clamp(this.target + (wheelDelta > 0 ? -1 : 1), 0.0f, maxOffset());
        return true;
    }

    void reset() {
        this.offset = 0.0f;
        this.target = 0.0f;
    }

    /** Whether there are more rows than fit on screen. */
    boolean overflows() {
        return this.rows > this.room;
    }

    int rowCount() {
        return this.rows;
    }

    /** The topmost row on screen, which may be part way under the header. */
    int first() {
        return Math.max(0, Math.min((int) Math.floor(this.offset), this.rows - this.room));
    }

    /** The row after the last one the list has room for. */
    int end() {
        return Math.min(this.rows, first() + this.room);
    }

    /**
     * The row after the last one to draw. Part way between two rows the list is shifted up by that
     * part, and the row below the last one fills the room that opens at the bottom.
     */
    int drawnEnd() {
        return fraction() > 0.0f ? Math.min(this.rows, end() + 1) : end();
    }

    /** How much of the topmost row has slid under the header, from 0 to just below 1. */
    float fraction() {
        return clamp(this.offset - first(), 0.0f, 0.999f);
    }

    private int maxOffset() {
        return Math.max(0, this.rows - this.room);
    }

    private static float clamp(float value, float min, float max) {
        return Math.max(min, Math.min(max, value));
    }
}
