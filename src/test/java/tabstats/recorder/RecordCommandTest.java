package tabstats.recorder;

import org.junit.jupiter.api.Test;
import tabstats.recorder.RecordCommand.Step;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RecordCommandTest {
    private static final long WARNED = 1_000L;

    private static Step step(String command, boolean recording, long warnedAt, long now) {
        return RecordCommand.step(command.split(" "), recording, warnedAt, now);
    }

    @Test
    void startsOnlyWhenConfirmedAfterTheWarning() {
        assertEquals(Step.WARN, step("ts record start", false, 0L, WARNED));
        assertEquals(Step.START, step("ts record confirm", false, WARNED, WARNED + 5_000L));
        assertEquals(Step.START, step("ts record CONFIRM", false, WARNED, WARNED + RecordCommand.CONFIRM_WITHIN_MS));
    }

    @Test
    void warnsAgainWithoutAWarningThatIsRecent() {
        assertEquals(Step.WARN, step("ts record start", false, WARNED, WARNED + 5_000L));
        assertEquals(Step.WARN, step("ts record confirm", false, 0L, WARNED));
        assertEquals(Step.WARN, step("ts record confirm", false, WARNED, WARNED + RecordCommand.CONFIRM_WITHIN_MS + 1L));
    }

    @Test
    void stopsOnlyWhenTold() {
        assertEquals(Step.STOP, step("ts record stop", true, 0L, WARNED));
        assertEquals(Step.NOT_ON, step("ts record stop", false, WARNED, WARNED));
        assertEquals(Step.ALREADY_ON, step("ts record start", true, 0L, WARNED));
        assertEquals(Step.ALREADY_ON, step("ts record confirm", true, 0L, WARNED));
    }

    @Test
    void anythingElseOnlyExplains() {
        assertEquals(Step.USAGE, step("ts record", true, 0L, WARNED));
        assertEquals(Step.USAGE, step("ts record", false, WARNED, WARNED));
        assertEquals(Step.USAGE, step("ts record yes", false, WARNED, WARNED));
    }
}
