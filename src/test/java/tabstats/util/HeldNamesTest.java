package tabstats.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;

class HeldNamesTest {
    private final HeldNames held = new HeldNames();

    @Test
    void whoWroteIsHandedOutOnce() {
        this.held.hold("Hans", 1);
        this.held.hold("Klaus", 1);
        this.held.hold("hans", 1);
        assertEquals(Arrays.asList("Hans", "Klaus"), this.held.take(1));
        assertEquals(Collections.emptyList(), this.held.take(1));
    }

    @Test
    void whoLeftIsNotHandedOut() {
        this.held.hold("Hans", 1);
        this.held.hold("Klaus", 1);
        this.held.drop("HANS");
        assertEquals(Collections.singletonList("Klaus"), this.held.take(1));
    }

    @Test
    void nobodyIsTakenIntoAnotherWorld() {
        this.held.hold("Hans", 1);
        assertEquals(Collections.emptyList(), this.held.take(2));
        this.held.hold("Hans", 2);
        this.held.hold("Klaus", 3);
        assertEquals(Collections.singletonList("Klaus"), this.held.take(3));
    }

    @Test
    void aBusyLobbyDoesNotFillTheMemory() {
        for (int i = 0; i < 1_000; i++) {
            this.held.hold("Hans" + i, 1);
        }
        assertEquals(HeldNames.MAX_NAMES, this.held.take(1).size());
    }
}
