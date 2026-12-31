package tabstats.util;

import org.junit.jupiter.api.Test;

import java.util.HashSet;
import java.util.Set;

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
    void everyMapIsListedOnce() {
        Set<String> keys = new HashSet<>();
        for (String name : BedwarsMaps.names()) {
            assertTrue(keys.add(BedwarsMaps.key(name)), name);
        }
        assertEquals("santasrush", BedwarsMaps.key("Santa's Rush"));
    }
}
