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
        assertEquals(Step.WARN, step("ts record", false, 0L, WARNED));
        assertEquals(Step.START, step("ts record confirm", false, WARNED, WARNED + 5_000L));
        assertEquals(Step.START, step("ts record CONFIRM", false, WARNED, WARNED + RecordCommand.CONFIRM_WITHIN_MS));
    }

    @Test
    void anythingElseWarnsAgain() {
        assertEquals(Step.WARN, step("ts record", false, WARNED, WARNED + 5_000L));
        assertEquals(Step.WARN, step("ts record yes", false, WARNED, WARNED + 5_000L));
        assertEquals(Step.WARN, step("ts record confirm", false, 0L, WARNED));
        assertEquals(Step.WARN, step("ts record confirm", false, WARNED, WARNED + RecordCommand.CONFIRM_WITHIN_MS + 1L));
    }

    @Test
    void stopsWithoutAsking() {
        assertEquals(Step.STOP, step("ts record", true, 0L, WARNED));
        assertEquals(Step.ALREADY_ON, step("ts record confirm", true, 0L, WARNED));
    }
}
