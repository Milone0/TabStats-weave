package tabstats.util;

/**
 * Tells a game that starts from one that was already running when the player came into it, or when
 * the mod was switched on: only the first has a pre-game lobby that ended just now.
 *
 * <p>A lobby ends with the start banner, which {@link LobbyParties#isWaiting} follows. One that was
 * left for another world has not started.
 */
public final class GameStart {
    /** The game shows its teams this soon after the lobby ended, a move into another world included. */
    static final long WINDOW_MS = 15_000L;

    private boolean waiting;
    /** When a lobby last ended, or 0 without one whose game is still to be noticed. */
    private long lobbyEndedAt;

    /**
     * Call every tick.
     *
     * @param waiting whether the player is in a pre-game lobby
     * @param left whether a lobby gone since the last call was left, or out of sight, rather than started
     */
    public void tick(boolean waiting, boolean left, long now) {
        if (this.waiting && !waiting && !left) {
            this.lobbyEndedAt = now;
        }
        this.waiting = waiting;
    }

    /**
     * Whether a game that shows its teams now is only just starting. The teams may come ahead of the
     * banner, so a lobby that has not ended yet counts too.
     */
    public boolean isStarting(long now) {
        return this.waiting || this.lobbyEndedAt != 0L && now - this.lobbyEndedAt < WINDOW_MS;
    }

    /** The start was made use of; coming back into the game right away is not another one. */
    public void done() {
        this.lobbyEndedAt = 0L;
    }
}
