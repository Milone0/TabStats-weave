package tabstats.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameMapsTest {
    @Test
    void bedWarsHasSoloToFoursOnly() {
        GameMaps maps = GameMaps.of(Gamemodes.BEDWARS);
        assertEquals(Arrays.asList("Solo & Doubles", "3s & 4s"), maps.modes());
        assertEquals(104 + 98, maps.names().size(), "no map is listed twice");
        assertTrue(maps.isFor("sky rise", "Solo & Doubles"));
        assertFalse(maps.isFor("Sky Rise", "3s & 4s"));
        assertFalse(maps.isKnown("Invicta"), "a map of Castle");
    }

    @Test
    void skyWarsMapsCanBeForTwoModes() {
        GameMaps maps = GameMaps.of(Gamemodes.SKYWARS);
        assertEquals(Arrays.asList("Solo & Doubles", "Mini", "Mega"), maps.modes());
        assertTrue(maps.isFor("Chateau", "Solo & Doubles"));
        assertTrue(maps.isFor("Chateau", "Mini"));
        assertEquals(1, maps.names().stream().filter("Chateau"::equals).count());
        assertTrue(maps.isFor("Sandwars", "Solo & Doubles"));
        assertTrue(maps.isFor("Sandwars", "Mini"));
        assertTrue(maps.isFor("Northern", "Mega"));
    }

    @Test
    void otherGamemodesHaveNone() {
        assertNull(GameMaps.of(Gamemodes.DUELS));
        assertNull(GameMaps.of(null));
    }

    @Test
    void aNameIsComparedWithoutSpacesAndSigns() {
        assertEquals("santasrush", GameMaps.key("Santa's Rush"));
    }
}
