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

    private void startTeams() {
        feed(BAR, "§f§l                 Bridge Doubles", "", "        §f§lOpponents: §7Hans, Klaus", BAR);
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
        end("       §7Me   §b[MVP§c+§b] Hans§e§l WINNER!");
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
        endOfTeams();
        assertCounts(this.stats.getCounts(), 0, 0, 0, 1);
        feed(BAR, "TITLE PROGRESS:", "Your Overall Winstreak: 0 -> 1 NEW BEST", "Your Bridge Doubles Winstreak: 0 -> 1", BAR);
        assertCounts(this.stats.getCounts(), 1, 0, 0, 1);
    }

    /** From a log: Bridge Doubles names no winner at all. */
    private void endOfTeams() {
        feed(BAR, "                         Bridge Doubles - 03:23", "", "                  Damage Dealt: 127.5❤", "",
                "                     Most Kills - Me - 10", "", BAR);
    }

    @Test
    void aLostTeamDuelIsReadFromTheWinstreak() {
        start();
        endOfTeams();
        feed("Your Overall Winstreak: 1,005 -> 0");
        assertCounts(this.stats.getCounts(), 0, 1, 0, 0);

        start();
        end("       Me WINNER!  Hans");
        feed("Your Overall Winstreak: 0 -> 1");
        assertCounts(this.stats.getCounts(), 1, 1, 0, 0);
    }

    /** From a recording: no winstreak was shown after the duel, and only the title told how it ended. */
    @Test
    void aTeamDuelIsReadFromTheTitle() {
        start();
        this.stats.offerTitle("§e§lMe scored!§r", "§9", 0L);
        assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
        this.stats.offerTitle("§c§lRED WINS!§r", "§9", 0L);
        endOfTeams();
        assertCounts(this.stats.getCounts(), 0, 1, 0, 0);
        feed("Your Overall Winstreak: 1 -> 0");
        assertCounts(this.stats.getCounts(), 0, 1, 0, 0);

        start();
        this.stats.offerTitle("§9§lBLUE WINS!§r", "§9", 0L);
        assertCounts(this.stats.getCounts(), 1, 1, 0, 0);
        feed("Your stats did not change because this is a private game!");
        assertCounts(this.stats.getCounts(), 0, 1, 0, 0);
    }

    @Test
    void aTitleCountsOnceAndOnlyWithAKnownTeam() {
        start();
        this.stats.offerTitle("§c§lRED WINS!§r", "§7", 0L);
        this.stats.offerTitle("§c§lRED WINS!§r", "§a[VIP§6+§a] ", 0L);
        this.stats.offerTitle("§c§lRED WINS!§r", null, 0L);
        assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
        end("       Me WINNER!  Hans");
        this.stats.offerTitle("§6§lVICTORY!§r", "§a", 0L);
        assertCounts(this.stats.getCounts(), 1, 0, 0, 0);
    }

    @Test
    void theKillerMayNotBeTheLastWord() {
        start();
        feed("Hans was sniped into the void by Me and Klaus.", "Hans was peeled by Me using Sword of 3,128 Kills.",
                "Hans got WOOF'D by Me into the void using Sword of 3,128 Kills.", "Me consumed Hans");
        assertCounts(this.stats.getCounts(), 0, 0, 4, 0);

        feed("Hans was sniped into the void by Klaus and Me.", "Hans consumed Me", "Me w4s kn0ck3d 1nt0 th3 v01d by Hans using Katana.");
        assertCounts(this.stats.getCounts(), 0, 0, 4, 2);
    }

    @Test
    void aMessageWrittenBackwardsIsReadToo() {
        start();
        feed(".slliK 230,1 fo drowS gnisu snaH yb dellik saw eM", ".eM yb dellik saw snaH");
        assertCounts(this.stats.getCounts(), 0, 0, 1, 1);
    }

    @Test
    void theResultCountsAfterComingBack() {
        startTeams();
        SessionLines.enterWorld(this.stats, this.game, 600_000L);
        feed("Hans has rejoined.", "Hans was killed by Me.");
        assertCounts(this.stats.getCounts(), 0, 1, 0, 0);
        feed("Me has rejoined.");
        assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
        endOfTeams();
        feed("Your Overall Winstreak: 0 -> 0");
        assertCounts(this.stats.getCounts(), 0, 1, 0, 0);
    }

    @Test
    void aDuelInThePartyOrAPrivateOneIsTakenBack() {
        for (String why : new String[] {"you dueled someone in your party!", "this is a private game!"}) {
            start();
            feed("Hans was killed by Me.");
            end("       Me WINNER!  Hans");
            feed("Your stats did not change because " + why);
            assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
        }
    }

    @Test
    void aDuelThatDoesNotCountIsNotCountedWhenLeftEither() {
        start();
        feed("No stats will be affected in this round!", "Hans was killed by Me.", "Me was killed by Hans.");
        SessionLines.enterWorld(this.stats, this.game, 600_000L);
        assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
        assertCounts(this.history, 0, 0, 0, 0);

        start();
        feed("Hans was killed by Me.");
        assertCounts(this.stats.getCounts(), 0, 0, 1, 0);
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
    void leavingATeamDuelIsALoss() {
        startTeams();
        SessionLines.enterWorld(this.stats, this.game, 600_000L);
        end("       Hans WINNER!  Me");
        assertCounts(this.stats.getCounts(), 0, 1, 0, 0);
    }

    /** From a recording: /rejoin does not lead back into a duel against one opponent. */
    @Test
    void leavingADuelAgainstOneOpponentIsALoss() {
        start();
        feed("Me was knocked into the void by Hans.", "Hans was knocked into the void by Me.");
        SessionLines.enterWorld(this.stats, this.game, 22_000L);
        assertCounts(this.stats.getCounts(), 0, 1, 1, 1);
        assertCounts(this.history, 0, 1, 1, 1);
        SessionLines.enterWorld(this.stats, this.game, 30_000L);
        assertCounts(this.stats.getCounts(), 0, 1, 1, 1);
    }

    @Test
    void leavingAfterTheEndIsNoLoss() {
        start();
        end("       Me WINNER!  Hans");
        SessionLines.enterWorld(this.stats, this.game, 600_000L);
        assertCounts(this.stats.getCounts(), 1, 0, 0, 0);

        start();
        end("       a result that nobody understands");
        SessionLines.enterWorld(this.stats, this.game, 1_200_000L);
        assertCounts(this.stats.getCounts(), 1, 0, 0, 0);
    }

    @Test
    void leavingIsNoLossWhenTheEndMayHaveGoneUnseen() {
        start();
        this.stats.mayBeOver();
        SessionLines.enterWorld(this.stats, this.game, 600_000L);
        assertCounts(this.stats.getCounts(), 0, 0, 0, 0);
    }

    @Test
    void comingBackAfterAllTakesTheLossBack() {
        start();
        SessionLines.enterWorld(this.stats, this.game, 600_000L);
        assertCounts(this.stats.getCounts(), 0, 1, 0, 0);
        feed("Me has rejoined.");
        end("       Me WINNER!  Hans");
        assertCounts(this.stats.getCounts(), 1, 0, 0, 0);
        assertCounts(this.history, 1, 0, 0, 0);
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
        assertCounts(this.stats.getCounts(), 0, 1, 0, 0);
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
