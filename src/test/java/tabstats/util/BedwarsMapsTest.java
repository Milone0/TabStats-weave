package tabstats.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BedwarsMapsTest {
    @Test
    void someMapsAreSlowInSoloAndDoubles() {
        assertTrue(BedwarsMaps.isSlow("Airshow", "BEDWARS_EIGHT_ONE"));
        assertTrue(BedwarsMaps.isSlow("Airshow", "BEDWARS_EIGHT_TWO"));
        assertFalse(BedwarsMaps.isSlow("Sky Rise", "BEDWARS_EIGHT_TWO"));
    }

    @Test
    void someAreSlowInSoloOnly() {
        assertTrue(BedwarsMaps.isSlow("Lotus", "BEDWARS_EIGHT_ONE"));
        assertFalse(BedwarsMaps.isSlow("Lotus", "BEDWARS_EIGHT_TWO"));
    }

    @Test
    void noneIsInOtherModes() {
        assertFalse(BedwarsMaps.isSlow("Airshow", "BEDWARS_FOUR_FOUR"));
        assertFalse(BedwarsMaps.isSlow("Airshow", "BEDWARS_EIGHT_TWO_RUSH"));
        assertFalse(BedwarsMaps.isSlow("Airshow", "solo_normal"));
        assertFalse(BedwarsMaps.isSlow("Airshow", null));
        assertFalse(BedwarsMaps.isSlow(null, "BEDWARS_EIGHT_TWO"));
    }

    @Test
    void everySlowMapIsOnTheListForSoloAndDoubles() {
        int slow = 0;
        for (String name : BedwarsMaps.LIST.names()) {
            if (BedwarsMaps.isSlow(name) || BedwarsMaps.isSlowInSoloOnly(name)) {
                assertTrue(BedwarsMaps.LIST.isFor(name, "Solo & Doubles"), name);
                slow++;
            }
        }
        assertEquals(20, slow);
    }
}
