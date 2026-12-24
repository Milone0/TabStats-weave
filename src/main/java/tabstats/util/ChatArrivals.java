package tabstats.util;

import java.util.ArrayDeque;
import java.util.Deque;

/**
 * When chat messages arrived from the server. They are handled on the client thread, which may
 * hang for a moment and then gets to all of them at once.
 */
public final class ChatArrivals {
    /** Messages that never come up again, those above the hotbar say, make room for new ones. */
    private static final int MAX_KEPT = 256;

    private static final class Arrival {
        private final Object message;
        private final long at;

        private Arrival(Object message, long at) {
            this.message = message;
            this.at = at;
        }
    }

    private final Deque<Arrival> arrivals = new ArrayDeque<>();

    /** Network thread. */
    public synchronized void arrived(Object message, long now) {
        if (this.arrivals.size() >= MAX_KEPT) {
            this.arrivals.removeFirst();
        }
        this.arrivals.addLast(new Arrival(message, now));
    }

    /**
     * When this very message arrived, or {@code now} when that is not known. Messages are asked
     * about in their order, so those before it are forgotten.
     */
    public synchronized long take(Object message, long now) {
        int before = 0;
        for (Arrival arrival : this.arrivals) {
            if (arrival.message == message) {
                for (int i = 0; i <= before; i++) {
                    this.arrivals.removeFirst();
                }
                return arrival.at;
            }
            before++;
        }
        return now;
    }
}
