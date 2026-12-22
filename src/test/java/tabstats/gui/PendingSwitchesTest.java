package tabstats.gui;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PendingSwitchesTest {
    @BeforeEach
    void forgetEarlierTests() {
        PendingSwitches.cancel("Urchin");
        PendingSwitches.cancel("Xadia");
    }

    @Test
    void anUndisturbedCheckTurnsTheSourceOnOnce() {
        Object token = PendingSwitches.begin("Urchin");
        assertTrue(PendingSwitches.isPending("Urchin"));

        assertTrue(PendingSwitches.settle("Urchin", token));
        assertFalse(PendingSwitches.isPending("Urchin"));
        assertFalse(PendingSwitches.settle("Urchin", token));
    }

    @Test
    void aLateAnswerDoesNothingOnceCancelled() {
        Object token = PendingSwitches.begin("Urchin");
        PendingSwitches.cancel("Urchin");

        assertFalse(PendingSwitches.settle("Urchin", token));
    }

    @Test
    void onlyTheLatestAttemptCounts() {
        Object first = PendingSwitches.begin("Urchin");
        Object second = PendingSwitches.begin("Urchin");

        assertFalse(PendingSwitches.settle("Urchin", first));
        assertTrue(PendingSwitches.isPending("Urchin"), "the old answer leaves the new attempt alone");
        assertTrue(PendingSwitches.settle("Urchin", second));
    }

    @Test
    void sourcesDoNotAffectEachOther() {
        Object token = PendingSwitches.begin("Urchin");
        PendingSwitches.begin("Xadia");
        PendingSwitches.cancel("Xadia");

        assertTrue(PendingSwitches.settle("Urchin", token));
    }
}
