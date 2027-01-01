package tabstats.event;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class EventBusTest {
    /** The bus is one for the whole game, so the events of these tests are their own. */
    private static final class Ping extends CancellableEvent {
    }

    private static final class Pong extends CancellableEvent {
    }

    private static final List<String> CALLS = new ArrayList<>();

    private static final class First {
        @SubscribeEvent
        public void on(Ping event) {
            CALLS.add("first");
            event.setCancelled(true);
            throw new IllegalStateException("must not get into the game");
        }
    }

    private static final class Second {
        @SubscribeEvent
        public void on(Ping event) {
            CALLS.add("second " + event.isCancelled());
        }

        public void notMarked(Ping event) {
            CALLS.add("never");
        }
    }

    private static final class Wrong {
        @SubscribeEvent
        public void on() {
        }
    }

    @Test
    void listenersAreCalledInOrderEvenWhenOneFails() {
        EventBus.subscribe(new First());
        EventBus.subscribe(new Second());
        Ping ping = new Ping();
        EventBus.post(ping);
        EventBus.post(new Pong());
        assertEquals(Arrays.asList("first", "second true"), CALLS);
        assertTrue(ping.isCancelled());
    }

    @Test
    void aListenerWithoutAnEventIsAMistake() {
        assertThrows(IllegalArgumentException.class, () -> EventBus.subscribe(new Wrong()));
    }
}
