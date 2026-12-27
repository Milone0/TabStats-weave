package tabstats.util;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Deque;
import java.util.List;

/**
 * Keeps chat lines that came while the sidebar was gone, so that nobody could say which game they are of.
 * Hypixel takes the sidebar away for a moment just as a game starts, and has not sent it yet when a player
 * comes back into one: the start banner and "To leave Bed Wars, type /lobby" come right then.
 */
public final class HeldLines {
    /** The sidebar is back within a second. Without one for longer, this is a place that has none. */
    static final long MAX_AGE_MS = 5_000L;
    private static final int MAX_LINES = 100;

    /** A line and when it came. */
    public static final class Line {
        public final String text;
        public final long at;

        private Line(String text, long at) {
            this.text = text;
            this.at = at;
        }
    }

    private final Deque<Line> lines = new ArrayDeque<>();
    private int worldId;

    /** @param worldId of {@link GameState}: what was held in another world is dropped */
    public void hold(String text, int worldId, long now) {
        enterWorld(worldId);
        if (this.lines.size() == MAX_LINES) {
            this.lines.removeFirst();
        }
        this.lines.addLast(new Line(text, now));
    }

    /** Hands out what is held, in order. Call as soon as the game is known. */
    public List<Line> take(int worldId, long now) {
        enterWorld(worldId);
        if (this.lines.isEmpty()) {
            return Collections.emptyList();
        }
        List<Line> taken = new ArrayList<>(this.lines);
        this.lines.clear();
        taken.removeIf(line -> now - line.at > MAX_AGE_MS);
        return taken;
    }

    private void enterWorld(int id) {
        if (id != this.worldId) {
            this.worldId = id;
            this.lines.clear();
        }
    }
}
