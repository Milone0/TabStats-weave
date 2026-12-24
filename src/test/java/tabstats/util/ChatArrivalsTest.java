package tabstats.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class ChatArrivalsTest {
    private final ChatArrivals arrivals = new ChatArrivals();

    @Test
    void everyMessageKeepsTheTimeItArrived() {
        Object first = new Object();
        Object aboveTheHotbar = new Object();
        Object second = new Object();
        this.arrivals.arrived(first, 100L);
        this.arrivals.arrived(aboveTheHotbar, 150L);
        this.arrivals.arrived(second, 1_000L);

        assertEquals(100L, this.arrivals.take(first, 5_000L));
        assertEquals(1_000L, this.arrivals.take(second, 5_000L));
        assertEquals(5_000L, this.arrivals.take(second, 5_000L), "only once");
    }

    @Test
    void anUnknownMessageArrivedJustNowAndLosesNoOther() {
        Object known = new Object();
        this.arrivals.arrived(known, 100L);
        assertEquals(5_000L, this.arrivals.take(new Object(), 5_000L));
        assertEquals(100L, this.arrivals.take(known, 5_000L));
    }

    @Test
    void messagesNobodyAsksAboutDoNotPileUp() {
        Object first = new Object();
        this.arrivals.arrived(first, 100L);
        for (int i = 0; i < 1_000; i++) {
            this.arrivals.arrived(new Object(), 200L);
        }
        assertEquals(5_000L, this.arrivals.take(first, 5_000L));
    }
}
