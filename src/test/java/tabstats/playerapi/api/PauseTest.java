package tabstats.playerapi.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PauseTest {
    private final Pause pause = new Pause();

    @Test
    void nothingIsPausedAtFirst() {
        assertEquals(0L, this.pause.left(1_000L));
    }

    @Test
    void itEndsByItself() {
        this.pause.start(500L, 1_000L);
        assertEquals(500L, this.pause.left(1_000L));
        assertEquals(1L, this.pause.left(1_499L));
        assertEquals(0L, this.pause.left(1_500L));
        assertEquals(0L, this.pause.left(9_000L));
    }

    @Test
    void aShorterOneDoesNotCutItShort() {
        this.pause.start(500L, 1_000L);
        this.pause.start(100L, 1_100L);
        assertEquals(400L, this.pause.left(1_100L));
    }

    @Test
    void aLongerOneExtendsIt() {
        this.pause.start(500L, 1_000L);
        this.pause.start(900L, 1_100L);
        assertEquals(900L, this.pause.left(1_100L));
    }

    @Test
    void onlyTheFirstOfManyIsNews() {
        assertTrue(this.pause.start(500L, 1_000L));
        assertFalse(this.pause.start(900L, 1_100L));
        assertTrue(this.pause.start(500L, 2_000L), "the one before is over");
    }
}
