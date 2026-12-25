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
    /** The search is over, until the player respawns if it found nothing. */
    private boolean done;
    /** The bed is gone, and with it everything to guard in this game. */
    private boolean broken;

    /**
     * Call regularly from the start of the game on.
     *
     * @param nearest looks for the bed nearest to the player; null when there is none
     * @param broken  whether the bed at a position is known to be gone
     * @return the bed to guard, or null
     */
    public P update(long now, Supplier<P> nearest, Predicate<P> broken) {
        if (this.done || this.broken) {
            return null;
        }

        if (this.bed == null) {
            search(now, nearest);
        } else if (broken.test(this.bed)) {
            this.bed = null;
            this.broken = true;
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
     * search is over until they respawn; a bed found before that is still the right one.
     */
    public void missed() {
        this.done |= this.bed == null;
    }

    /**
     * The player has just respawned, which only happens at their own bed: one that was not found at
     * the start, as they were not there yet or the mod was off, is looked for again.
     */
    public void respawned() {
        this.searching = false;
        this.done = false;
    }

    /** Another world, so another game. */
    public void reset() {
        this.bed = null;
        this.searching = false;
        this.done = false;
        this.broken = false;
    }
}
