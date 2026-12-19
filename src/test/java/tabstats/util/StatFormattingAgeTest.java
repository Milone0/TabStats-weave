package tabstats.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class StatFormattingAgeTest {
    private static final long HOUR = 3_600_000L;

    @Test
    void agesAreRoundedDownToWholeHoursThenDays() {
        assertEquals("<1h", StatFormatting.age(-5L));
        assertEquals("<1h", StatFormatting.age(HOUR - 1));
        assertEquals("1h", StatFormatting.age(HOUR));
        assertEquals("17h", StatFormatting.age(17 * HOUR + 59 * 60_000L));
        assertEquals("47h", StatFormatting.age(47 * HOUR));
        assertEquals("2d", StatFormatting.age(48 * HOUR));
        assertEquals("9d", StatFormatting.age(9 * 24 * HOUR + 5 * HOUR));
    }
}
