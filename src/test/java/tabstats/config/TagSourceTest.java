package tabstats.config;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class TagSourceTest {
    @Test
    void configValuesRoundTrip() {
        for (TagSource source : TagSource.values()) {
            assertEquals(source, TagSource.fromConfig(source.configValue()));
        }
        assertEquals(TagSource.XADIA, TagSource.fromConfig(" Xadia "));
    }

    @Test
    void unknownValuesAreNull() {
        assertNull(TagSource.fromConfig(null));
        assertNull(TagSource.fromConfig(""));
        assertNull(TagSource.fromConfig("seraph"));
    }
}
