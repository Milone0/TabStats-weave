package tabstats.util;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class EncountersTest {
    private static final UUID HANS = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID KLAUS = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID NICK = UUID.fromString("33333333-3333-1333-8333-333333333333");
    private static final UUID OTHER_NICK = UUID.fromString("44444444-4444-1444-8444-444444444444");
    private static final UUID PLACEHOLDER = UUID.nameUUIDFromBytes("TabStatsNick:shadow".getBytes());
    private static final UUID NPC = UUID.fromString("55555555-5555-2555-8555-555555555555");
    private static final long MINUTE = 60_000L;
    private static final long START = 100 * MINUTE;

    private final GameState game = new GameState();
    private final Encounters encounters = new Encounters(this.game);

    private void enterWorld(long now) {
        this.game.enterWorld(new Object(), now);
    }

    private void waiting(boolean waiting, long now) {
        this.game.observe(true, waiting, false, false, now);
    }

    /** A new world with a pre-game lobby, whose game starts at that time. */
    private void start(long now) {
        enterWorld(now - MINUTE);
        waiting(true, now - MINUTE);
        this.game.started(now);
        waiting(false, now);
    }

    private void meet(UUID player, String name, long now) {
        this.encounters.meet(player, name, now);
    }

    /** A whole game with that player, starting at that time, and the way out of it. */
    private void play(UUID player, String name, long start) {
        start(start);
        meet(player, name, start + 6_000L);
        enterWorld(start + 5 * MINUTE);
    }

    @Test
    void everyGameTogetherCountsOnce() {
        play(HANS, "Hans", START);
        play(HANS, "Hans", START + 10 * MINUTE);
        assertEquals(2, this.encounters.gamesWith(HANS, "Hans", false));

        long start = START + 20 * MINUTE;
        start(start);
        assertEquals(3, this.encounters.gamesWith(HANS, "Hans", false), "the running game is included at once");
        meet(HANS, "Hans", start + 6_000L);
        meet(HANS, "Hans", start + 7_000L);
        assertEquals(3, this.encounters.gamesWith(HANS, "Hans", false));
        assertEquals(1, this.encounters.gamesWith(KLAUS, "Klaus", false));
    }

    @Test
    void aPreGameLobbyShowsTheGameToComeButLeavingItCountsNothing() {
        play(HANS, "Hans", START);

        assertEquals(2, this.encounters.gamesWith(HANS, "Hans", true));
        meet(HANS, "Hans", START + 10 * MINUTE);
        assertEquals(1, this.encounters.gamesWith(HANS, "Hans", false));
    }

    @Test
    void theMoveIntoTheGameRightAfterTheBannerKeepsTheGame() {
        start(START);
        enterWorld(START + 1_000L);
        meet(HANS, "Hans", START + 6_000L);
        enterWorld(START + MINUTE);

        assertEquals(1, this.encounters.gamesWith(HANS, "Hans", false));
    }

    @Test
    void aBannerInAGameThePlayerCameBackIntoStartsNoSecondOne() {
        play(HANS, "Hans", START);
        this.game.started(START + 6 * MINUTE);
        meet(HANS, "Hans", START + 7 * MINUTE);

        assertEquals(1, this.encounters.gamesWith(HANS, "Hans", false));
    }

    @Test
    void theNextLobbyCountsAGameToComeForWhoWasInTheLastOne() {
        play(HANS, "Hans", START);
        waiting(true, START + 6 * MINUTE);

        assertEquals(2, this.encounters.gamesWith(HANS, "Hans", true));
    }

    @Test
    void aGameThatEndsWithinSecondsCountsToo() {
        start(START);
        this.game.over();
        assertEquals(1, this.encounters.gamesWith(HANS, "Hans", false));
        meet(HANS, "Hans", START + 6_000L);
        enterWorld(START + 10_000L);

        assertEquals(1, this.encounters.gamesWith(HANS, "Hans", false));
    }

    @Test
    void whoIsCountedStaysSoWhenTheGameIsOver() {
        start(START);
        meet(HANS, "Hans", START + 6_000L);
        this.game.over();

        assertEquals(1, this.encounters.gamesWith(HANS, "Hans", false));
        assertEquals(1, this.encounters.gamesWith(HANS, "Hans", true), "revealed by a chat line");
    }

    @Test
    void aSecondBannerInTheSameWorldStartsNoSecondGame() {
        start(START);
        meet(HANS, "Hans", START + 6_000L);
        this.game.started(START + 5 * MINUTE);
        meet(HANS, "Hans", START + 6 * MINUTE);

        assertEquals(1, this.encounters.gamesWith(HANS, "Hans", false));
    }

    @Test
    void comingBackIntoARunningGameDoesNotCountItAgain() {
        play(HANS, "Hans", START);
        meet(HANS, "Hans", START + 6 * MINUTE);

        assertEquals(1, this.encounters.gamesWith(HANS, "Hans", false));
    }

    @Test
    void aNickIsRecognisedByItsNameWhateverItsUuid() {
        play(NICK, "Shadow", START);
        play(OTHER_NICK, "shadow", START + 10 * MINUTE);

        assertEquals(2, this.encounters.gamesWith(NICK, "Shadow", false));
        assertEquals(3, this.encounters.gamesWith(PLACEHOLDER, "Shadow", true), "read in the chat of a pre-game lobby");
        assertEquals(0, this.encounters.gamesWith(NICK, "Ghost", false));
    }

    @Test
    void aRealPlayerWithTheNameOfANickIsSomeoneElse() {
        play(NICK, "Hans", START);

        assertEquals(0, this.encounters.gamesWith(HANS, "Hans", false));
    }

    @Test
    void npcsAreNotCounted() {
        play(NPC, "Shop", START);

        assertEquals(0, this.encounters.gamesWith(NPC, "Shop", true));
    }

    @Test
    void aBannerAboutRewardsAfterTheResultStartsNoGame() {
        play(HANS, "Hans", START);
        // Back into the running game, to see its end
        this.game.over();
        this.game.started(START + 6 * MINUTE);
        meet(HANS, "Hans", START + 7 * MINUTE);
        assertEquals(1, this.encounters.gamesWith(HANS, "Hans", false));

        play(HANS, "Hans", START + 10 * MINUTE);
        assertEquals(2, this.encounters.gamesWith(HANS, "Hans", false), "the next world has games again");
    }

    @Test
    void leavingRightAfterTheBannerDoesNotCountTheNextLobby() {
        start(START);
        enterWorld(START + 2_000L);
        waiting(true, START + 2_000L);
        meet(HANS, "Hans", START + 20_000L);
        assertEquals(0, this.encounters.gamesWith(HANS, "Hans", false));
    }
}
