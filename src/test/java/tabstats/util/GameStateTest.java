package tabstats.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tabstats.util.GameState.Phase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameStateTest {
    private final GameState game = new GameState();
    private final Object first = new Object();
    private final Object second = new Object();

    @BeforeEach
    void join() {
        this.game.enterWorld(this.first, 1_000L);
    }

    private void waiting(boolean waiting, long now) {
        this.game.observe(true, waiting, false, false, now);
    }

    private void team(String team, long now) {
        this.game.teams(team != null, team, now);
    }

    private void assertState(Phase phase, boolean sawStart) {
        assertEquals(phase, this.game.getPhase());
        assertEquals(sawStart, this.game.sawStart());
    }

    @Test
    void aGameFromItsLobbyToItsEnd() {
        waiting(false, 1_000L);
        assertState(Phase.NONE, false);
        waiting(true, 1_100L);
        team(null, 1_100L);
        assertState(Phase.LOBBY, false);
        waiting(false, 5_000L);
        assertState(Phase.RUNNING, true);
        assertFalse(this.game.isOut(), "the teams are yet to come");
        team("Red", 5_500L);
        assertState(Phase.RUNNING, true);
        assertEquals("Red", this.game.getTeam());
        assertEquals(5_500L, this.game.getTeamsSince());
        this.game.over();
        assertState(Phase.OVER, true);
        this.game.started(90_000L);
        assertState(Phase.OVER, true);
    }

    @Test
    void theTeamsMayComeAheadOfTheBanner() {
        waiting(true, 1_100L);
        team("Red", 5_000L);
        assertState(Phase.RUNNING, true);
        waiting(true, 5_050L);
        assertState(Phase.RUNNING, true);
        this.game.started(5_100L);
        waiting(false, 5_100L);
        assertState(Phase.RUNNING, true);
        assertEquals(5_000L, this.game.getTeamsSince());
    }

    @Test
    void theGameMayBeInAnotherWorldThanItsLobby() {
        waiting(true, 1_100L);
        waiting(false, 5_000L);
        this.game.enterWorld(this.second, 6_000L);
        waiting(false, 6_000L);
        assertState(Phase.RUNNING, true);
        team("Red", 8_000L);
        assertState(Phase.RUNNING, true);
    }

    @Test
    void teamsLongAfterTheLobbyAreNoStart() {
        waiting(true, 1_100L);
        waiting(false, 5_000L);
        team("Red", 5_000L + GameState.START_MS);
        assertState(Phase.RUNNING, false);
    }

    @Test
    void comingBackIntoARunningGameIsNoStart() {
        waiting(true, 1_100L);
        waiting(false, 5_000L);
        team("Red", 5_500L);
        this.game.enterWorld(this.second, 7_000L);
        assertState(Phase.NONE, false);
        assertNull(this.game.getTeam());
        waiting(false, 7_000L);
        this.game.enterWorld(new Object(), 9_000L);
        team("Red", 9_500L);
        assertState(Phase.RUNNING, false);
    }

    @Test
    void leavingALobbyForARunningGameIsNoStart() {
        waiting(true, 1_100L);
        this.game.enterWorld(this.second, 2_000L);
        waiting(false, 2_000L);
        team("Red", 2_500L);
        assertState(Phase.RUNNING, false);
    }

    @Test
    void leavingALobbyForTheNextOneIsNoStart() {
        waiting(true, 1_100L);
        this.game.enterWorld(this.second, 2_000L);
        assertState(Phase.NONE, false);
        waiting(true, 2_000L);
        assertState(Phase.LOBBY, false);
    }

    @Test
    void aGameLeftRightAfterItsStartEndsInTheLobby() {
        waiting(true, 1_100L);
        waiting(false, 5_000L);
        this.game.enterWorld(this.second, 6_000L);
        this.game.observe(true, false, true, false, 7_000L);
        assertState(Phase.NONE, false);
    }

    @Test
    void aGameLeftForTheNextLobbyStartsAgainThere() {
        waiting(true, 1_100L);
        waiting(false, 5_000L);
        this.game.enterWorld(this.second, 6_000L);
        waiting(true, 6_000L);
        assertState(Phase.LOBBY, false);
        waiting(false, 30_000L);
        assertState(Phase.RUNNING, true);
    }

    @Test
    void anotherBannerInTheLobbyStartsNothing() {
        waiting(true, 1_100L);
        this.game.started(2_000L);
        waiting(false, 2_000L);
        waiting(true, 3_000L);
        assertState(Phase.LOBBY, false);
    }

    @Test
    void whatWasKnownOfTheLastWorldDoesNotHideALobby() {
        // Hypixel's answer is still about the main lobby when the own join line comes
        this.game.observe(true, true, true, false, 1_100L);
        this.game.observe(true, true, true, false, 1_150L);
        assertState(Phase.LOBBY, false);
    }

    @Test
    void aGameTheModWasOffAtTheStartOfHasNotBeenSeen() {
        waiting(true, 1_100L);
        this.game.observe(false, false, false, false, 2_000L);
        assertState(Phase.NONE, false);
        waiting(false, 6_000L);
        team("Red", 6_000L);
        assertState(Phase.RUNNING, false);
    }

    @Test
    void switchedOnInALobbyItSeesTheStart() {
        this.game.observe(false, false, false, false, 1_000L);
        waiting(true, 2_000L);
        waiting(false, 5_000L);
        assertState(Phase.RUNNING, true);
    }

    @Test
    void switchedOffDuringAGameItHasMissedPartOfIt() {
        waiting(true, 1_100L);
        waiting(false, 5_000L);
        team("Red", 5_500L);
        this.game.observe(false, false, false, false, 60_000L);
        waiting(false, 70_000L);
        team("Red", 70_000L);
        assertState(Phase.RUNNING, false);
        assertEquals(70_000L, this.game.getTeamsSince());
    }

    @Test
    void respawningIsNotBeingOut() {
        // The tab list takes the team away for the 5 s, 10 after coming back into the game
        team("Red", 2_000L);
        this.game.teams(true, null, 3_000L);
        this.game.teams(true, null, 12_900L);
        assertTrue(this.game.isRespawning());
        assertFalse(this.game.isOut());
        assertEquals("Red", this.game.getTeam());
        team("Red", 13_000L);
        assertFalse(this.game.isRespawning());
        this.game.teams(true, null, 20_000L);
        this.game.teams(true, null, 20_000L + GameState.RESPAWN_MS);
        assertTrue(this.game.isOut(), "a final death that the chat did not show");
        assertFalse(this.game.isRespawning());
        assertNull(this.game.getTeam());
    }

    @Test
    void theTeamsOfTheOthersShowAStartToo() {
        // Under a nick the mod did not see the player take
        waiting(true, 1_100L);
        this.game.teams(true, null, 5_000L);
        assertState(Phase.RUNNING, true);
        assertFalse(this.game.isOut(), "their own team was never known");
    }

    @Test
    void aFinalDeathCountsBeforeTheTabListShowsIt() {
        team("Red", 2_000L);
        this.game.died();
        this.game.teams(true, null, 2_100L);
        assertTrue(this.game.isOut());
        assertFalse(this.game.isRespawning());
        this.game.enterWorld(this.second, 3_000L);
        assertFalse(this.game.isOut());
        assertState(Phase.NONE, false);
    }

    @Test
    void theOwnTeamIsKnownAfterTheFinalDeathUntilTheGameIsLeft() {
        team("Red", 2_000L);
        this.game.died();
        this.game.teams(true, null, 2_100L);
        assertNull(this.game.getTeam());
        assertEquals("Red", this.game.getOwnTeam());
        this.game.over();
        assertEquals("Red", this.game.getOwnTeam());
        this.game.enterWorld(this.second, 3_000L);
        assertNull(this.game.getOwnTeam());
    }

    @Test
    void aGameWithoutTeamsRunsFromItsStartLine() {
        waiting(true, 1_100L);
        this.game.offer(Gamemodes.SKYWARS, "§eCages opened! §cFIGHT!", 5_000L);
        assertState(Phase.RUNNING, true);
        // Nothing ends the lobby in LobbyParties here
        waiting(true, 5_050L);
        assertState(Phase.RUNNING, true);
        this.game.died();
        assertTrue(this.game.isOut());
        this.game.enterWorld(this.second, 6_000L);
        assertState(Phase.NONE, false);
    }

    @Test
    void theStartLineOfSkywarsStartsNothingElsewhere() {
        this.game.offer(Gamemodes.BEDWARS, "§eCages opened! §cFIGHT!", 5_000L);
        assertState(Phase.NONE, false);
    }

    @Test
    void aBannerWithoutALobbyIsNoSeenStart() {
        this.game.started(5_000L);
        assertState(Phase.RUNNING, false);
    }

    @Test
    void aGameWithoutTeamsLeftRightAfterItsStartDoesNotGoOnInTheMainLobby() {
        this.game.offer(Gamemodes.SKYWARS, "Cages opened! FIGHT!", 5_000L);
        this.game.enterWorld(this.second, 6_000L);
        waiting(false, 4_999L + GameState.CONFIRM_MS);
        assertEquals(Phase.RUNNING, this.game.getPhase());
        waiting(false, 5_000L + GameState.CONFIRM_MS);
        assertState(Phase.NONE, false);
    }

    @Test
    void aGameWithoutTeamsGoesOnInItsOwnWorld() {
        waiting(true, 1_100L);
        waiting(false, 5_000L);
        this.game.enterWorld(this.second, 6_000L);
        this.game.observe(true, false, false, true, 5_000L + GameState.START_MS);
        assertState(Phase.RUNNING, true);
        waiting(false, 60_000L);
        assertState(Phase.RUNNING, true);
    }

    @Test
    void anEndedGameStaysOverWhenTheModIsSwitchedOffAndOn() {
        team("Red", 2_000L);
        this.game.over();
        this.game.observe(false, false, false, false, 3_000L);
        waiting(false, 4_000L);
        team("Red", 4_000L);
        this.game.started(4_500L);
        assertEquals(Phase.OVER, this.game.getPhase());
        this.game.enterWorld(this.second, 5_000L);
        assertEquals(Phase.NONE, this.game.getPhase());
    }

    @Test
    void disconnectingEndsEverything() {
        waiting(true, 1_100L);
        waiting(false, 5_000L);
        this.game.enterWorld(null, 6_000L);
        assertState(Phase.NONE, false);
        this.game.enterWorld(this.second, 7_000L);
        team("Red", 8_000L);
        assertState(Phase.RUNNING, false);
    }

    @Test
    void aSlowAnswerOfHypixelDoesNotEndTheGame() {
        this.game.started(5_000L);
        this.game.enterWorld(this.second, 13_000L);
        int leaves = this.game.getLeaves();
        waiting(false, 5_000L + GameState.START_MS);
        this.game.observe(true, false, false, true, 24_000L);
        waiting(false, 90_000L);
        assertEquals(Phase.RUNNING, this.game.getPhase());
        assertEquals(leaves, this.game.getLeaves());
    }

    @Test
    void whoDiesIsInAGame() {
        this.game.started(5_000L);
        this.game.enterWorld(this.second, 6_000L);
        int leaves = this.game.getLeaves();
        this.game.died();
        waiting(false, 90_000L);
        assertTrue(this.game.isOut());
        assertEquals(leaves, this.game.getLeaves());
    }

    @Test
    void aLeaveIsCountedOnceItIsClear() {
        waiting(true, 1_100L);
        waiting(false, 5_000L);
        int leaves = this.game.getLeaves();
        this.game.enterWorld(this.second, 6_000L);
        assertEquals(leaves, this.game.getLeaves(), "this may be the game's own world");
        waiting(true, 6_500L);
        assertEquals(leaves + 1, this.game.getLeaves());
        this.game.enterWorld(new Object(), 8_000L);
        assertEquals(leaves + 2, this.game.getLeaves());
    }

    @Test
    void teamsShowThatTheMoveWasIntoTheGame() {
        waiting(true, 1_100L);
        waiting(false, 5_000L);
        this.game.enterWorld(this.second, 6_000L);
        int leaves = this.game.getLeaves();
        team("Red", 7_000L);
        waiting(false, 60_000L);
        assertState(Phase.RUNNING, true);
        assertEquals(leaves, this.game.getLeaves());
    }

    @Test
    void everyWorldHasItsOwnNumber() {
        int id = this.game.getWorldId();
        this.game.enterWorld(this.first, 2_000L);
        assertEquals(id, this.game.getWorldId());
        this.game.enterWorld(this.second, 3_000L);
        assertNotEquals(id, this.game.getWorldId());
    }
}
