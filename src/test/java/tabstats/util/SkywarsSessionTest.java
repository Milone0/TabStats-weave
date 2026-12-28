package tabstats.util;

import org.junit.jupiter.api.Test;

import static tabstats.util.SessionLines.BAR;

class SkywarsSessionTest {
    private static final long LATER = 600_000L;

    private final SessionStats stats = new SkywarsSession(0L, (result, count, now) -> { });

    private final GameState game = new GameState();

    private void feed(String... lines) {
        SessionLines.feed(this.stats, LATER, lines);
    }

    private void start() {
        feed("§eCages opened! §cFIGHT!");
        this.game.started(LATER);
    }

    private void end(String winners) {
        feed(BAR, "§f§l                      SkyWars", "", winners, "",
                "     §e§l1st Killer §7- §b[MVP§c+§b] Me§7 - 7", "     §6§l2nd Killer §7- §7Hans§7 - 3", "", BAR);
    }

    private void assertCounts(int wins, int losses, int kills, int deaths) {
        SessionLines.assertCounts(this.stats.getCounts(), wins, losses, kills, deaths);
    }

    @Test
    void countsOwnKillsWhateverTheMessageSays() {
        start();
        feed("§cHans §ewas slain by §aMe§e.", "Hans took the L to Me.", "Hans was thrown into the void by Me",
                "Hans was crusaded by the knight Me.");
        assertCounts(0, 0, 4, 0);

        feed("Hans was killed by Klaus.", "Hans was killed by Me2.", "Hans blew up.", "Hans was killed by Klaus, assisted by Me.",
                "§7Klaus§7: Hans was killed by Me", "Party > Klaus was killed by Me", "You are now friends with Me",
                "The party was transferred to Me", "[VIP] Hans has invited Me");
        assertCounts(0, 0, 4, 0);
    }

    @Test
    void aWinIsReadFromTheSummary() {
        start();
        end("     §e§lWinners §7- §b[MVP§c+§b] Hans§7, §7Me");
        feed("You won! Want to play again? Click here!");
        assertCounts(1, 0, 0, 0);
    }

    @Test
    void theWordsAfterAWinCountWithoutASummary() {
        start();
        feed("§aYou won! §eWant to play again? §b§lClick here!");
        assertCounts(1, 0, 0, 0);
    }

    @Test
    void aDeathCountsOnceAndLeavingAfterItIsALoss() {
        start();
        feed("Me was thrown into the void by Hans.", "§cYou died! §eWant to play again? §b§lClick here!");
        assertCounts(0, 0, 0, 1);
        SessionLines.enterWorld(this.stats, this.game, LATER);
        assertCounts(0, 1, 0, 1);
    }

    @Test
    void aPrivateGameWithModifiersIsNotCounted() {
        feed("Hans has enabled private game modifiers!");
        start();
        feed("Hans was killed by Me.", "Me fell into the void.");
        end("     Winner - Hans");
        assertCounts(0, 0, 0, 0);
    }

    @Test
    void theTeamCanWinAfterTheOwnDeath() {
        start();
        feed("Me fell into the void.");
        end("     Winners - Hans, Me");
        SessionLines.enterWorld(this.stats, this.game, 2 * LATER);
        assertCounts(1, 0, 0, 1);
    }

    @Test
    void somebodyElseWinningIsALossButNotForASpectator() {
        end("     Winner - Hans");
        assertCounts(0, 0, 0, 0);
        start();
        end("     Winner - Hans");
        assertCounts(0, 1, 0, 0);
    }

    @Test
    void theWaitingLobbyCountsNothing() {
        feed("Me has joined (3/12)!", "Hans was killed by Me.", "Me fell into the void.");
        start();
        feed("Me has found Legendary Knight Kit in the Soul Well!");
        assertCounts(0, 0, 0, 0);
    }

    @Test
    void aPrivateGameLeftRightAfterItsStartIsNotCounted() {
        feed("Hans has enabled private game modifiers!");
        start();
        this.game.started(0L);
        SessionLines.enterWorld(this.stats, this.game, 1_000L);
        this.game.observe(true, false, true, false, 2_000L);
        this.stats.follow(this.game, 2_000L);
        assertCounts(0, 0, 0, 0);

        start();
        SessionLines.enterWorld(this.stats, this.game, 2 * LATER);
        assertCounts(0, 1, 0, 0);
    }

    @Test
    void leavingAfterTheWinnersWereNamedIsNoLoss() {
        start();
        feed(SessionLines.BAR, "     Winner - Me");
        SessionLines.enterWorld(this.stats, this.game, 2 * LATER);
        assertCounts(0, 0, 0, 0);
    }

    @Test
    void leavingAliveIsALoss() {
        start();
        SessionLines.enterWorld(this.stats, this.game, 2 * LATER);
        assertCounts(0, 1, 0, 0);
    }

    @Test
    void disconnectingAfterTheDeathIsALossOnce() {
        start();
        feed("Me fell into the void.");
        this.stats.leave(LATER);
        assertCounts(0, 1, 0, 1);

        this.stats.leave(LATER + 50L);
        SessionLines.enterWorld(this.stats, this.game, 2 * LATER);
        assertCounts(0, 1, 0, 1);
    }

    @Test
    void disconnectingAliveIsALoss() {
        start();
        this.stats.leave(LATER);
        assertCounts(0, 1, 0, 0);
    }
}
