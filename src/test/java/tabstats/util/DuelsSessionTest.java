package tabstats.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static tabstats.util.SessionLines.BAR;
import static tabstats.util.SessionLines.assertCounts;

class DuelsSessionTest {
    /** What reached the history, which a session reset must not change. */
    private final GameCounts history = new GameCounts();
    private final SessionStats stats = new DuelsSession(0L, (result, count, now) -> this.history.add(result, count));

    private final GameState game = new GameState();

    private void feed(String... lines) {
        SessionLines.feed(this.stats, 0L, lines);
    }

    private void start() {
        feed(BAR, "§f§l                 Sumo Duel", "      §e§lEliminate your opponents!", "",
                "        §f§lOpponent: §b[MVP§c+§b] Hans", BAR);
        this.game.started(0L);
    }

    private void end(String result) {
        feed(BAR, "              §f§lSumo Duel §7- §a§l00:23", "", result, "", BAR);
        this.game.over();
    }

    @Test
    void theWinnerStandsInFront() {
        start();
        feed("§cHans §7was killed by §aMe§7.");
        end("       §7Me§e§l WINNER!  §b[MVP§c+§b] Hans");
        feed("YOU WON! Want to play again? CLICK HERE! ");
        assertCounts(this.stats.getCounts(), 1, 0, 1, 0);

        start();
        feed("Me was knocked into the void by Hans.");
        end("       §b[MVP§c+§b] Hans§e§l WINNER!  §7Me");
        assertCounts(this.stats.getCounts(), 1, 1, 1, 1);
    }

    @Test
    void withoutTheOwnNameTheLineAfterTheBannerDecides() {
        start();
        end("       Red Team WINNER!  Blue Team");
        assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
        feed("YOU WON! Want to play again? CLICK HERE! ");
        assertCounts(this.stats.getCounts(), 1, 0, 0, 0);

        start();
        end("       WINNER! Hans  Me");
        feed("You lost! Want to play again? Click here!");
        assertCounts(this.stats.getCounts(), 1, 1, 0, 0);
    }

    @Test
    void theTeamCanWinAfterTheOwnDeath() {
        start();
        feed("Me was killed by Hans.", "You died! Want to play again? Click here!");
        end("       Me, Klaus WINNER!  Hans, Peter");
        assertCounts(this.stats.getCounts(), 1, 0, 0, 1);
    }

    @Test
    void aModeWithRespawnsCountsEveryDeath() {
        start();
        feed("Me was killed by Hans.", "Me fell into the void.", "Hans was killed by Me.", "Me scored a goal! (1-0)", "Me scored!");
        assertCounts(this.stats.getCounts(), 0, 0, 1, 2);
    }

    @Test
    void aPrivateDuelIsTakenBack() {
        start();
        feed("Hans was killed by Me.");
        end("       Me WINNER!  Hans");
        start();
        feed("Me was killed by Hans.");
        this.stats.reset(0L);
        feed("Hans was killed by Me.");
        end("       Me WINNER!  Hans");
        feed("§eYour stats did not change because you /duel'ed your opponent!");
        assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
        assertCounts(this.history, 1, 0, 1, 0);
    }

    @Test
    void chatAndSpectatingCountNothing() {
        feed("Hans was killed by Me.");
        end("       Me WINNER!  Hans");
        start();
        feed("§7Hans§7: Me WINNER!  Klaus", "Hans: YOU WON! ");
        assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
    }

    @Test
    void leavingBeforeTheEndCountsAsNothing() {
        start();
        SessionLines.enterWorld(this.stats, this.game, 600_000L);
        end("       Hans WINNER!  Me");
        assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
    }

    @Test
    void linesThatOnlyEndInANameAreNoKills() {
        start();
        feed("[MVP+] Hans gifted a Mystery Box to Me!", "Me (17.5❤) scored!", "Hans found a treasure for Me!");
        assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
    }

    @Test
    void aPrivateDuelPastMidnightIsTakenBackFromTheRightDay() {
        java.util.Map<Long, Integer> kills = new java.util.HashMap<>();
        SessionStats session = new DuelsSession(0L, (result, count, now) -> {
            if (result == GameResult.KILL) {
                kills.merge(now, count, Integer::sum);
            }
        });
        SessionLines.feed(session, 0L, BAR, "      §e§lEliminate your opponents!", "        §f§lOpponent: §7Hans", BAR);
        SessionLines.feed(session, 1_000L, "Hans was killed by Me.");
        SessionLines.feed(session, 2_000L, "Hans was killed by Me.");
        SessionLines.feed(session, 3_000L, "§eYour stats did not change because you /duel'ed your opponent!");
        assertEquals(java.util.Collections.singleton(0), new java.util.HashSet<>(kills.values()));
        assertEquals(2, kills.size());
        assertCounts(session.getCounts(), 0, 0, 0, 0);
    }

    @Test
    void aDuelThatWasNotRecognisedDoesNotTakeBackTheOneBefore() {
        start();
        feed("Hans was killed by Me.");
        end("       Me WINNER!  Hans");
        SessionLines.enterWorld(this.stats, this.game, 1_000L);
        feed("§eYour stats did not change because you /duel'ed your opponent!");
        assertCounts(this.stats.getCounts(), 1, 0, 1, 0);
        assertCounts(this.history, 1, 0, 1, 0);
    }

    @Test
    void aDuelLeftRightAfterItsStartDoesNotGoOnInTheLobby() {
        start();
        SessionLines.enterWorld(this.stats, this.game, 1_000L);
        this.game.observe(true, false, true, false, 2_000L);
        this.stats.follow(this.game, 2_000L);
        feed("Hans was killed by Me.", "YOU WON! Want to play again? CLICK HERE! ");
        assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
    }

    @Test
    void theDuelGoesOnInItsOwnWorld() {
        start();
        SessionLines.enterWorld(this.stats, this.game, 1_000L);
        this.game.observe(true, false, false, true, 60_000L);
        this.stats.follow(this.game, 60_000L);
        end("       Hans WINNER!  Me");
        assertCounts(this.stats.getCounts(), 0, 1, 0, 0);
    }

    @Test
    void theModSwitchedOffAndOnDuringADuelStillSeesItsEnd() {
        start();
        this.game.observe(false, false, false, false, 60_000L);
        this.stats.follow(this.game, 60_000L);
        end("       Me WINNER!  Hans");
        assertCounts(this.stats.getCounts(), 1, 0, 0, 0);
    }
}
