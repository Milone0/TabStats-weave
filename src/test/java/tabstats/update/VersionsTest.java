package tabstats.update;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionsTest {
    @Test
    void theWeaveBuildNumberDecidesBetweenPortsOfTheSameVersion() {
        assertTrue(Versions.isNewer("1.3.0-weave.8", "1.3.0-weave.7"));
        assertTrue(Versions.isNewer("1.3.0-weave.10", "1.3.0-weave.9"));
        assertFalse(Versions.isNewer("1.3.0-weave.7", "1.3.0-weave.7"));
        assertFalse(Versions.isNewer("1.3.0-weave.6", "1.3.0-weave.7"));
    }

    @Test
    void aNewUpstreamVersionBeatsAnyBuildOfAnOlderOne() {
        assertTrue(Versions.isNewer("1.3.1-weave.1", "1.3.0-weave.12"));
        assertTrue(Versions.isNewer("1.4.0-weave.1", "1.3.9-weave.3"));
        assertFalse(Versions.isNewer("1.2.9-weave.20", "1.3.0-weave.1"));
    }

    @Test
    void tagsLoseTheirLeadingV() {
        assertEquals("1.3.0-weave.7", Versions.fromTag("v1.3.0-weave.7"));
        assertEquals("1.3.0-weave.7", Versions.fromTag(" V1.3.0-weave.7 "));
        assertEquals("1.3.0-weave.7", Versions.fromTag("1.3.0-weave.7"));
        assertEquals(0, Versions.compare(Versions.fromTag("v1.3.0-weave.7"), "1.3.0-weave.7"));
    }

    @Test
    void missingTrailingNumbersCountAsZero() {
        assertEquals(0, Versions.compare("1.3", "1.3.0"));
        assertTrue(Versions.isNewer("1.3.0-weave.1", "1.3.0"));
    }

    @Test
    void somethingWithoutNumbersIsNeverNewer() {
        assertThrows(IllegalArgumentException.class, () -> Versions.compare("latest", "1.3.0"));
        assertFalse(Versions.isNewer("latest", "1.3.0-weave.7"));
        assertFalse(Versions.isNewer(null, "1.3.0-weave.7"));
        assertFalse(Versions.isNewer("1.3.0-weave.8", null));
    }
}
