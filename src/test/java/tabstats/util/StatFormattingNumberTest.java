package tabstats.util;

import org.junit.jupiter.api.Test;
import tabstats.playerapi.api.stats.StatInt;
import tabstats.playerapi.api.stats.StatString;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatFormattingNumberTest {
    private static double number(String shown) {
        return StatFormatting.number(new StatString("X", shown));
    }

    @Test
    void colourCodesAndDecorationsAroundTheNumberAreIgnored() {
        assertEquals(3.45, number("§a3.45"), 1e-9);
        assertEquals(85, number("§a~85"), 1e-9);
        assertEquals(123, number("§7[123✫]"), 1e-9);
        assertEquals(1234, number("§61,234"), 1e-9);
    }

    @Test
    void aNumberColouredDigitByDigitIsReadWhole() {
        // Rainbow prestiges colour every digit of the star on its own
        assertEquals(1500, number("§c[§61§e5§a0§b0§d✪§5]"), 1e-9);
    }

    @Test
    void valuesWithoutANumberAreNaN() {
        assertTrue(Double.isNaN(number("§7-")));
        assertTrue(Double.isNaN(number("")));
        assertTrue(Double.isNaN(number(null)));
        assertTrue(Double.isNaN(StatFormatting.number(null)));
    }

    @Test
    void numberStatsAreTakenAsTheyAre() {
        assertEquals(0, StatFormatting.number(new StatInt("X", "missing", null)), 1e-9);
    }
}
