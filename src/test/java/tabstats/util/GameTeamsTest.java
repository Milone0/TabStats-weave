package tabstats.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class GameTeamsTest {

    @Test
    void aTeamPrefixIsABoldLetterInTheTeamColour() {
        assertEquals("Red", GameTeams.fromPrefix("§c§lR §c"));
        assertEquals("Blue", GameTeams.fromPrefix("§9§lB §9"));
        assertEquals("Gray", GameTeams.fromPrefix("§8§lS §8"));
    }

    @Test
    void aRankPrefixIsNoTeam() {
        assertNull(GameTeams.fromPrefix("§b[MVP§c+§b] "));
        assertNull(GameTeams.fromPrefix("§7"));
        assertNull(GameTeams.fromPrefix(""));
        assertNull(GameTeams.fromPrefix(null));
    }

    @Test
    void teamWordsIgnoreCase() {
        assertEquals("Red", GameTeams.fromWord("RED"));
        assertEquals("Gray", GameTeams.fromWord("grey"));
        assertNull(GameTeams.fromWord("Hans"));
    }

    @Test
    void aTeamIsWrittenInItsOwnColour() {
        assertEquals("§cRed", GameTeams.colored("Red"));
        assertEquals("Nobody", GameTeams.colored("Nobody"));
    }

    @Test
    void theColourCodeOfATeam() {
        assertEquals('9', GameTeams.colorCode("Blue"));
        assertEquals('8', GameTeams.colorCode("Gray"));
        assertEquals('f', GameTeams.colorCode("Nobody"));
    }

    @Test
    void tellsWhoseBedWasDestroyed() {
        assertEquals("Blue", GameTeams.ofDestroyedBed("§f§lBED DESTRUCTION > §9Blue Bed §7was destroyed by §cMe§7!", "Red"));
        assertEquals("Red", GameTeams.ofDestroyedBed("\nBED DESTRUCTION > Your Bed was destroyed by Hans!\n", "Red"));
        assertNull(GameTeams.ofDestroyedBed("Hans: BED DESTRUCTION > Blue Bed was destroyed by Me!", "Red"));
        assertNull(GameTeams.ofDestroyedBed("Hans was killed by Klaus.", "Red"));
    }
}
