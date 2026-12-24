package tabstats.listener;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoShoutListenerTest {
    @Test
    void theModeDecidesWhenItIsKnown() {
        assertTrue(AutoShoutListener.isSolo(1, Arrays.asList("Red", "Red")));
        assertFalse(AutoShoutListener.isSolo(2, Arrays.asList("Red", "Blue")), "teams may be short of a player");
    }

    @Test
    void withoutAModeSharedTeamsDecide() {
        assertTrue(AutoShoutListener.isSolo(0, Arrays.asList("Red", "Blue", null, null)));
        assertFalse(AutoShoutListener.isSolo(0, Arrays.asList("Red", "Blue", "Red")));
    }

    @Test
    void comingBackIntoTheSameGameIsNoNewGame() {
        assertTrue(AutoShoutListener.isSameGame("mini1A", "mini1A", 60_000L, false));
        assertFalse(AutoShoutListener.isSameGame("mini2B", "mini1A", 60_000L, false));
        assertFalse(AutoShoutListener.isSameGame("mini1A", "mini1A", 2 * 60 * 60_000L, false), "used again for a later game");
        assertFalse(AutoShoutListener.isSameGame(null, null, 0L, false));
    }

    @Test
    void aNewGameOnTheSameServerIsToldByItsLobby() {
        assertFalse(AutoShoutListener.isSameGame("mini1A", "mini1A", 60_000L, true));
    }
}
