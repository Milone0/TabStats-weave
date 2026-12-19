package tabstats.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class StatsSourceTest {
    @Test
    void whatIsSavedReadsBack() {
        for (StatsSource source : StatsSource.values()) {
            assertEquals(source, StatsSource.fromConfig(source.configValue()));
        }
    }

    @Test
    void spellingDoesNotMatter() {
        assertEquals(StatsSource.HYPIXEL, StatsSource.fromConfig(" Hypixel "));
        assertEquals(StatsSource.BORDIC, StatsSource.fromConfig("BORDIC"));
    }

    @Test
    void anUnknownOrMissingValueIsLeftToTheCaller() {
        // The caller decides: a config from before the choice existed keeps a stored key in use
        assertNull(StatsSource.fromConfig(""));
        assertNull(StatsSource.fromConfig(null));
        assertNull(StatsSource.fromConfig("abyss"));
    }
}
