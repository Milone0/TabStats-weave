package tabstats.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameStartTest {
    private final GameStart start = new GameStart();

    @Test
    void aGameWithoutItsLobbyWasRunningAlready() {
        this.start.tick(false, true, true, 1_000L);
        this.start.tick(false, true, false, 1_050L);
        assertFalse(this.start.isStarting(1_050L));
    }

    @Test
    void theEndOfTheLobbyIsTheStart() {
        this.start.tick(true, true, true, 1_000L);
        assertTrue(this.start.isStarting(1_000L), "the teams may come ahead of the banner");
        this.start.tick(false, true, false, 2_000L);
        assertTrue(this.start.isStarting(2_500L));
        assertFalse(this.start.isStarting(2_000L + GameStart.WINDOW_MS));
    }

    @Test
    void theGameMayBeInAnotherWorldThanItsLobby() {
        this.start.tick(true, true, true, 1_000L);
        this.start.tick(false, true, false, 2_000L);
        this.start.tick(false, true, true, 3_000L);
        assertTrue(this.start.isStarting(4_000L));
    }

    @Test
    void leavingALobbyForARunningGameIsNoStart() {
        this.start.tick(true, true, true, 1_000L);
        this.start.tick(false, true, true, 2_000L);
        assertFalse(this.start.isStarting(2_500L));
    }

    @Test
    void comingBackRightAfterTheStartIsNoSecondOne() {
        this.start.tick(true, true, true, 1_000L);
        this.start.tick(false, true, false, 2_000L);
        this.start.done();
        this.start.tick(false, true, true, 6_000L);
        assertFalse(this.start.isStarting(7_000L));
    }

    @Test
    void aLobbyTheModWasSwitchedOffInHasNotStarted() {
        this.start.tick(true, true, true, 1_000L);
        this.start.tick(true, false, false, 2_000L);
        this.start.tick(false, true, false, 3_000L);
        assertFalse(this.start.isStarting(3_000L));

        this.start.tick(true, true, false, 4_000L);
        this.start.tick(false, false, false, 5_000L);
        assertFalse(this.start.isStarting(5_000L));
    }

    @Test
    void aBannerAfterTheTeamsIsNoSecondStart() {
        this.start.tick(true, true, true, 1_000L);
        this.start.done();
        this.start.tick(false, true, false, 1_050L);
        this.start.done();
        this.start.tick(false, true, true, 5_000L);
        assertFalse(this.start.isStarting(6_000L));
    }
}
