package tabstats.util;

import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Finds the player's own bed at the start of a game and keeps to it until it is broken. The search
 * runs whether or not the alert is on: later in the game the nearest bed may be anybody's.
 *
 * @param <P> a position
 */
public final class BedWatch<P> {
    /** Long enough for the island's chunks to arrive; after that the player may have left it. */
    static final long SEARCH_FOR_MS = 10_000L;
    static final long SEARCH_EVERY_MS = 1_000L;

    private P bed;
    private boolean searching;
    private long searchingSince;
    private long lastSearch;
    /** Nothing more to do in this game: no bed found, or it is gone. */
    private boolean done;

    /**
     * Call regularly from the start of the game on.
     *
     * @param nearest looks for the bed nearest to the player; null when there is none
     * @param broken  whether the bed at a position is known to be gone
     * @return the bed to guard, or null
     */
    public P update(long now, Supplier<P> nearest, Predicate<P> broken) {
        if (this.done) {
            return null;
        }

        if (this.bed == null) {
            search(now, nearest);
        } else if (broken.test(this.bed)) {
            this.bed = null;
            this.done = true;
        }
        return this.bed;
    }

    private void search(long now, Supplier<P> nearest) {
        if (!this.searching) {
            this.searching = true;
            this.searchingSince = now;
        } else if (now - this.searchingSince > SEARCH_FOR_MS) {
            this.done = true;
            return;
        } else if (now - this.lastSearch < SEARCH_EVERY_MS) {
            return;
        }

        this.lastSearch = now;
        this.bed = nearest.get();
    }

    /**
     * The mod is off while a game is on. By the time it is back the player may be anywhere, so the
     * search is over; a bed found before that is still the right one.
     */
    public void missed() {
        this.done |= this.bed == null;
    }

    /** Another world, so another game. */
    public void reset() {
        this.bed = null;
        this.searching = false;
        this.done = false;
    }
}
