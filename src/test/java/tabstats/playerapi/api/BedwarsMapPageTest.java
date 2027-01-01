package tabstats.playerapi.api;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class BedwarsMapPageTest {
    @Test
    void theMapsAreTheFileOrUnderMaps() {
        assertEquals(2, BedwarsMapPage.mapsIn("[{},{}]").size());
        assertEquals(1, BedwarsMapPage.mapsIn("{\"meta\":{},\"maps\":[{}]}").size());
    }

    @Test
    void anythingElseHasNone() {
        assertNull(BedwarsMapPage.mapsIn(""));
        assertNull(BedwarsMapPage.mapsIn("<html>404</html>"));
        assertNull(BedwarsMapPage.mapsIn("{\"meta\":{}}"));
        assertNull(BedwarsMapPage.mapsIn("{\"maps\":3}"));
    }
}
