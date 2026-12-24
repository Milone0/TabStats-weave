package tabstats.update;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class VersionsTest {
    @Test
    void featuresRaiseTheMiddleNumberAndFixesTheLast() {
        assertTrue(Versions.isNewer("1.7.1", "1.7.0"));
        assertTrue(Versions.isNewer("1.8.0", "1.7.12"));
        assertTrue(Versions.isNewer("1.10.0", "1.9.3"));
        assertFalse(Versions.isNewer("1.7.0", "1.7.0"));
    }

    @Test
    void theNewNumberingIsAnUpdateForTheOldOne() {
        assertTrue(Versions.isNewer(Versions.fromTag("v1.7.0"), "1.3.0-weave.9"));
        assertFalse(Versions.isNewer("1.3.0-weave.9", "1.7.0"));
    }

    @Test
    void theOldNumberingStillComparesByBuild() {
        assertTrue(Versions.isNewer("1.3.0-weave.8", "1.3.0-weave.7"));
        assertTrue(Versions.isNewer("1.3.0-weave.10", "1.3.0-weave.9"));
        assertFalse(Versions.isNewer("1.3.0-weave.7", "1.3.0-weave.7"));
        assertFalse(Versions.isNewer("1.3.0-weave.6", "1.3.0-weave.7"));
    }

    @Test
    void inTheOldNumberingTheVersionComesBeforeTheBuild() {
        assertTrue(Versions.isNewer("1.3.1-weave.1", "1.3.0-weave.12"));
        assertTrue(Versions.isNewer("1.4.0-weave.1", "1.3.9-weave.3"));
        assertFalse(Versions.isNewer("1.2.9-weave.20", "1.3.0-weave.1"));
    }

    @Test
    void tagsLoseTheirLeadingV() {
        assertEquals("1.7.0", Versions.fromTag("v1.7.0"));
        assertEquals("1.7.0", Versions.fromTag(" V1.7.0 "));
        assertEquals("1.7.0", Versions.fromTag("1.7.0"));
        assertEquals(0, Versions.compare(Versions.fromTag("v1.7.0"), "1.7.0"));
    }

    @Test
    void missingTrailingNumbersCountAsZero() {
        assertEquals(0, Versions.compare("1.3", "1.3.0"));
        assertTrue(Versions.isNewer("1.3.0.1", "1.3.0"));
    }

    @Test
    void somethingWithoutNumbersIsNeverNewer() {
        assertThrows(IllegalArgumentException.class, () -> Versions.compare("latest", "1.3.0"));
        assertFalse(Versions.isNewer("latest", "1.7.0"));
        assertFalse(Versions.isNewer(null, "1.7.0"));
        assertFalse(Versions.isNewer("1.8.0", null));
    }
}
