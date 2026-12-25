package tabstats.util;

import org.junit.jupiter.api.Test;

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
    void aRespawnCorrectsTheStartButNotTheOtherWayRound() {
        this.owners.startedAt("a", "Red");
        this.owners.startedAt("a", "Blue");
        this.owners.startedAt("b", "Red");
        assertEquals("Red", this.owners.ownerOf("a", true));
        assertNull(this.owners.ownerOf("b", true));

        this.owners.respawnedAt("b", "Red");
        assertNull(this.owners.ownerOf("a", true), "a team has one bed");
        assertEquals("Red", this.owners.ownerOf("b", true));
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

    @Test
    void aNewGameStartsOver() {
        teams("Red", "Blue");
        this.owners.bedDestroyed("Red");
        this.owners.reset();
        teams("Red");
        assertEquals("Red", this.owners.ownerOf("a", true));
    }
}
