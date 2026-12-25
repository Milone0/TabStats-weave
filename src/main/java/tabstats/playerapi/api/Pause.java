package tabstats.playerapi.api;

/**
 * Until when an API is not to be asked. What calls for a pause, and for how long, is up to whoever
 * asks that API; this only keeps the time, for every thread alike.
 */
public final class Pause {
    private volatile long until;

    /** How much longer nothing may be asked, 0 when it may be asked now. */
    public long left(long now) {
        return Math.max(0L, this.until - now);
    }

    /**
     * Pauses from {@code now} on. A longer pause already running stays: the answer to a request sent
     * before it must not cut it short.
     *
     * @return whether no pause was running before, so that of many failures at once only one is logged
     */
    public synchronized boolean start(long millis, long now) {
        boolean wasOver = left(now) == 0L;
        this.until = Math.max(this.until, now + millis);
        return wasOver;
    }

    /** Ends the pause, so one test does not leave the next waiting. */
    void lift() {
        this.until = 0L;
    }
}
