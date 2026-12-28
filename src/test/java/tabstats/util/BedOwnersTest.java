package tabstats.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BedOwnersTest {
    private final BedOwners<String> owners = new BedOwners<>();

    private void teams(String... teams) {
        for (String team : teams) {
            this.owners.plays(team);
        }
    }

    @Test
    void twoRespawnsCorrectTheStartButNotTheOtherWayRound() {
        this.owners.startedAt("a", "Red");
        this.owners.startedAt("a", "Blue");
        this.owners.startedAt("b", "Red");
        assertEquals("Red", this.owners.ownerOf("a", true));
        assertNull(this.owners.ownerOf("b", true));

        this.owners.respawnedAt("b", "Red");
        assertEquals("Red", this.owners.ownerOf("a", true), "one may be wrong");
        this.owners.respawnedAt("b", "Red");
        this.owners.startedAt("b", "Blue");
        assertNull(this.owners.ownerOf("a", true), "a team has one bed");
        assertEquals("Red", this.owners.ownerOf("b", true));
    }

    /** From a recording: a Red player seemed to respawn at Blue's bed, where they had died. */
    @Test
    void oneRespawnDoesNotOverruleAnother() {
        this.owners.respawnedAt("a", "Red");
        this.owners.respawnedAt("b", "Blue");
        this.owners.respawnedAt("b", "Red");
        assertEquals("Red", this.owners.ownerOf("a", false));
        assertEquals("Blue", this.owners.ownerOf("b", false));

        this.owners.respawnedAt("a", "Red");
        this.owners.respawnedAt("b", "Red");
        assertEquals("Blue", this.owners.ownerOf("b", false), "the respawn between them settled it");

        this.owners.respawnedAt("b", "Red");
        assertEquals("Red", this.owners.ownerOf("b", false), "twice in a row");
        assertNull(this.owners.ownerOf("a", false));
    }

    @Test
    void theLastTeamWithABedOwnsTheLastBed() {
        teams("Red", "Blue", "Green", "Pink");
        this.owners.startedAt("a", "Red");
        this.owners.bedDestroyed("Blue");
        assertNull(this.owners.ownerOf("c", true), "Green or Pink");

        this.owners.bedDestroyed("Pink");
        assertEquals("Green", this.owners.ownerOf("c", true));
        assertNull(this.owners.ownerOf("c", false));

        this.owners.bedDestroyed("Green");
        assertNull(this.owners.ownerOf("c", true));
    }

    @Test
    void aBedIsSoughtUntilItIsFoundOrDestroyed() {
        assertTrue(this.owners.isBedSought("Red"));
        this.owners.respawnedAt("a", "Red");
        assertFalse(this.owners.isBedSought("Red"));

        assertTrue(this.owners.isBedSought("Blue"));
        this.owners.bedDestroyed("Blue");
        assertFalse(this.owners.isBedSought("Blue"));
    }

    private static List<Integer> teamBeds(BedOwners<Integer> owners, Integer... beds) {
        // Beds that are their own height
        return owners.teamBeds(Arrays.asList(beds), bed -> bed);
    }

    @Test
    void bedsFarAboveOrBelowThoseOfTheTeamsAreDecoration() {
        BedOwners<Integer> owners = new BedOwners<>();
        assertEquals(Arrays.asList(66, 75, 5), teamBeds(owners, 66, 75, 5), "no team's bed is known yet");

        owners.startedAt(75, "Red");
        assertEquals(Arrays.asList(66, 75, 5), teamBeds(owners, 66, 75, 5), "a single one may be wrong");

        owners.startedAt(66, "Blue");
        assertEquals(Arrays.asList(66, 75, 5), teamBeds(owners, 66, 75, 5), "one of them is wrong, but which");
    }

    @Test
    void theHeightOfMostTeamBedsCounts() {
        BedOwners<String> owners = new BedOwners<>();
        owners.startedAt("66a", "Red");
        owners.startedAt("66b", "Blue");
        owners.respawnedAt("05a", "Green");
        assertEquals(Arrays.asList("66a", "66c"), owners.teamBeds(Arrays.asList("66a", "05a", "66c", "05b"),
                bed -> Integer.parseInt(bed.substring(0, 2))));
    }

    @Test
    void severalBedsWithoutATeamAreNotAllTheLastTeams() {
        this.owners.respawnedAt("a", "Red");
        assertTrue(this.owners.isAtMostOneLeft(Arrays.asList("a", "b")));
        assertFalse(this.owners.isAtMostOneLeft(Arrays.asList("a", "b", "decoration")));
    }

    @Test
    void aBedDestroyedOutOfSightIsNotTheLastTeams() {
        this.owners.respawnedAt("a", "Red");
        assertFalse(this.owners.isAtMostOneLeft(Arrays.asList("a", "b", "c")));
        this.owners.bedDestroyed("Red");
        assertFalse(this.owners.isAtMostOneLeft(Arrays.asList("a", "b", "c")), "that was a");
        this.owners.bedDestroyed("Green");
        assertTrue(this.owners.isAtMostOneLeft(Arrays.asList("a", "b", "c")));
    }

    @Test
    void aNewGameStartsOver() {
        teams("Red", "Blue");
        this.owners.bedDestroyed("Red");
        this.owners.reset();
        teams("Red");
        assertEquals("Red", this.owners.ownerOf("a", true));
    }
}
