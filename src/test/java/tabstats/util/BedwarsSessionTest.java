package tabstats.util;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static tabstats.util.SessionLines.BAR;

class BedwarsSessionTest {
    private static final long LATER = 600_000L;

    private final SessionStats stats = new BedwarsSession(0L, (result, count, now) -> { });

    private final GameState game = new GameState();

    /** The nick is the player's, not the session's, so it would outlive the test. */
    @AfterEach
    void dropTheNick() {
        SessionStats.offerNick("Your nick has been reset!");
    }

    private void feed(String... lines) {
        SessionLines.feed(this.stats, 0L, lines);
    }

    private void start() {
        feed(BAR, "§f§l              Bed Wars", "", "  §e§lProtect your bed and destroy the enemy beds.", "", BAR);
        this.game.started(0L);
    }

    private void end(String winners) {
        feed(BAR, "§f§l              Bed Wars", "", winners, "",
                "     §e§l1st Killer §7- §b[MVP§c+§b] Me§7 - 7", "     §6§l2nd Killer §7- §7Hans§7 - 3", "", BAR);
    }

    private void assertGames(int wins, int losses) {
        assertEquals(wins, this.stats.getCounts().get(GameResult.WIN), "wins");
        assertEquals(losses, this.stats.getCounts().get(GameResult.LOSS), "losses");
    }

    @Test
    void countsOwnFinalsOnly() {
        feed("§cHans §7was killed by §aMe§7. §b§lFINAL KILL!",
                "Hans was Me's final #1,234. FINAL KILL!",
                "Hans was killed by Klaus. FINAL KILL!",
                "Hans was killed by Me2. FINAL KILL!",
                "§cHans §7was killed by §aMe§7.");
        assertEquals(2, this.stats.getCounts().get(GameResult.FINAL_KILL));
        assertEquals(0, this.stats.getCounts().get(GameResult.FINAL_DEATH));

        feed("Me was killed by Hans. FINAL KILL!");
        assertEquals(2, this.stats.getCounts().get(GameResult.FINAL_KILL));
        assertEquals(1, this.stats.getCounts().get(GameResult.FINAL_DEATH));
    }

    @Test
    void ignoresLinesWrittenByPlayers() {
        feed("§c[RED] §7Hans§7: Klaus was killed by Me. FINAL KILL!",
                "Me: BED DESTRUCTION > Your Bed was destroyed by Hans!");
        assertEquals(0, this.stats.getCounts().get(GameResult.FINAL_KILL));
        assertEquals(0, this.stats.getCounts().get(GameResult.BED_LOST));
    }

    @Test
    void countsKillsThatAreNotFinalWhateverTheMessageSays() {
        feed("§r§cHans §r§7was killed by §r§aMe§r§7.§r",
                "§cHans §7was filled full of lead by §aMe§7.",
                "§cHans §7was §aMe§7's kill #1,234.",
                "§cHans§7 lost a drinking contest with §aMe§7.");
        assertEquals(4, this.stats.getCounts().get(GameResult.KILL));

        feed("§cHans §7was killed by §9Klaus§7.",
                "§aMe §7was killed by §cHans§7.",
                "§aMe §7fell into the void.",
                "§cHans §7was killed by §aMe§7. §b§lFINAL KILL!",
                "§eThe party was transferred to §b[MVP§c+§b] Me §eby §7Hans",
                "§c[RED] §7Hans§7: §7killed by §aMe");
        assertEquals(4, this.stats.getCounts().get(GameResult.KILL));
        assertEquals(1, this.stats.getCounts().get(GameResult.FINAL_KILL));
    }

    @Test
    void countsEveryRespawnCountdownOnce() {
        feed("§aMe §7fell into the void.",
                "§eYou will respawn in §c5 §eseconds!", "§eYou will respawn in §c4 §eseconds!",
                "§eYou will respawn in §c1 §esecond!", "§eYou have respawned!");
        assertEquals(1, this.stats.getCounts().get(GameResult.DEATH));

        feed("You will respawn in 4 seconds!", "You will respawn in 3 seconds!");
        assertEquals(2, this.stats.getCounts().get(GameResult.DEATH));

        // The line that ends a countdown went missing
        feed("You will respawn in 5 seconds!");
        assertEquals(3, this.stats.getCounts().get(GameResult.DEATH));

        feed("Me was killed by Hans. FINAL KILL!");
        assertEquals(3, this.stats.getCounts().get(GameResult.DEATH));
        assertEquals(1, this.stats.getCounts().get(GameResult.FINAL_DEATH));
    }

    @Test
    void countsKillsWithoutColours() {
        feed("Hans was knocked off a cliff by Me.", "Hans was killed by Klaus.", "Me was killed by Hans.",
                "The party was transferred to [VIP] Klaus by [VIP+] Me", "[VIP+] Me invited Hans to the party! They have 60 seconds to accept.");
        assertEquals(1, this.stats.getCounts().get(GameResult.KILL));
    }

    @Test
    void comingBackIntoAGameIsNoDeath() {
        feed("To leave Bed Wars, type /lobby", "Me reconnected.", "You will respawn in 10 seconds!",
                "You will respawn because you still have a bed!", "You will respawn in 9 seconds!", "You will respawn in 1 second!", "You have respawned!");
        assertEquals(0, this.stats.getCounts().get(GameResult.DEATH));

        feed("You will respawn in 5 seconds!");
        assertEquals(1, this.stats.getCounts().get(GameResult.DEATH));
    }

    @Test
    void theOtherModesStartWithAnotherText() {
        for (String[] banner : new String[][] {
                {"Bed Wars Ultimate", "Select an ultimate in the store! They will"},
                {"Bed Wars Lucky Blocks", "Collect Lucky Blocks from resource generators"},
                {"Bed Wars Rush", "All generators are maxed! Your bed has three"},
                {"Bed Wars", "Every few seconds brings a new surprise! Use"}}) {
            int losses = this.stats.getCounts().get(GameResult.LOSS);
            feed(BAR, banner[0], "", banner[1], "", BAR);
            end("          Red - Klaus");
            assertGames(0, losses + 1);
        }
    }

    @Test
    void aPrivateGameWithModifiersIsNotCounted() {
        start();
        feed("Hans has enabled private game modifiers!", "Hans was killed by Me. FINAL KILL!", "You will respawn in 5 seconds!");
        end("          Red - Me");
        assertGames(0, 0);
        assertEquals(0, this.stats.getCounts().get(GameResult.FINAL_KILL) + this.stats.getCounts().get(GameResult.DEATH));

        SessionLines.enterWorld(this.stats, this.game, LATER);
        start();
        end("          Red - Me");
        assertGames(1, 0);
    }

    @Test
    void aLongWinnerLineIsWrapped() {
        start();
        end("     Green - [MVP+] Hans, [MVP++] Klaus, [VIP+]\n                             Peter, Me");
        assertGames(1, 0);
    }

    @Test
    void resetKeepsTheGameBeingPlayed() {
        start();
        feed("§cHans §7was killed by §aMe§7.", "You will respawn in 5 seconds!",
                "Hans was killed by Me. FINAL KILL!", "BED DESTRUCTION > Your Bed was destroyed by Hans!");
        this.stats.reset(60_000L);
        assertEquals(0, this.stats.getCounts().get(GameResult.KILL) + this.stats.getCounts().get(GameResult.DEATH) + this.stats.getCounts().get(GameResult.FINAL_KILL) + this.stats.getCounts().get(GameResult.BED_LOST));
        assertEquals("1m", this.stats.duration(120_000L));

        end("          Red - Klaus");
        assertGames(0, 1);
    }

    @Test
    void countsBeds() {
        feed("§f§lBED DESTRUCTION > §9Blue Bed §7was destroyed by §cMe§7!",
                "BED DESTRUCTION > Red Bed was destroyed by Hans!",
                "BED DESTRUCTION > Your Bed was destroyed by Hans!");
        assertEquals(1, this.stats.getCounts().get(GameResult.BED_BROKEN));
        assertEquals(1, this.stats.getCounts().get(GameResult.BED_LOST));
    }

    @Test
    void readsTheResultFromTheEndSummary() {
        start();
        assertGames(0, 0);
        end("          §dPink §7- §b[MVP§c+§b] Me§7, §7Hans");
        assertGames(1, 0);

        start();
        end("          §cRed §7- §7Klaus");
        assertGames(1, 1);
    }

    @Test
    void aSingleBarDoesNotStopTheCounting() {
        feed(BAR);
        start();
        feed(BAR, "§cHans §7was killed by §aMe§7.", "You will respawn in 5 seconds!");
        end("          §dPink §7- §7Me");
        assertEquals(1, this.stats.getCounts().get(GameResult.KILL));
        assertEquals(1, this.stats.getCounts().get(GameResult.DEATH));
        assertGames(1, 0);
    }

    @Test
    void aBannerWithoutItsClosingBarEndsByItself() {
        feed(BAR, "              Bed Wars");
        this.stats.offer("§cHans §7was killed by §aMe§7.", "Me", 5_000L);
        assertEquals(1, this.stats.getCounts().get(GameResult.KILL));
    }

    @Test
    void aTeamCanWinAfterTheOwnFinalDeath() {
        start();
        feed("Me was killed by Klaus. FINAL KILL!");
        end("          Pink - Me, Hans");
        SessionLines.enterWorld(this.stats, this.game, LATER);
        assertGames(1, 0);
    }

    @Test
    void leavingAfterTheFinalDeathIsOneLoss() {
        start();
        feed("Me was killed by Klaus. FINAL KILL!");
        SessionLines.enterWorld(this.stats, this.game, LATER);
        this.stats.follow(this.game, LATER);
        assertGames(0, 1);
    }

    @Test
    void comingBackToWatchTheTeamWinTakesTheLossBack() {
        start();
        feed("Me was killed by Klaus. FINAL KILL!");
        SessionLines.enterWorld(this.stats, this.game, LATER);
        assertGames(0, 1);
        SessionLines.enterWorld(this.stats, this.game, 2 * LATER);
        feed("To leave Bed Wars, type /lobby", "Your bed was destroyed so you are a spectator!");
        end("          Pink - Me, Hans");
        assertGames(1, 0);

        SessionLines.enterWorld(this.stats, this.game, 3 * LATER);
        start();
        end("          Pink - Me, Hans");
        assertGames(2, 0);
    }

    @Test
    void theLossCountsOnceTheWholeTeamIsOut() {
        start();
        this.game.teams(true, "Yellow", 0L);
        this.stats.follow(this.game, 0L);
        feed("TEAM ELIMINATED > Red Team has been eliminated!", "Me was killed by Klaus. FINAL KILL!");
        this.game.died();
        this.game.teams(true, null, 1L);
        this.stats.follow(this.game, 1L);
        assertGames(0, 0);

        feed("TEAM ELIMINATED > Yellow Team has been eliminated!");
        assertGames(0, 1);
        end("          Red - Klaus");
        assertGames(0, 1);
        SessionLines.enterWorld(this.stats, this.game, LATER);
        assertGames(0, 1);

        SessionLines.enterWorld(this.stats, this.game, 2 * LATER);
        feed("To leave Bed Wars, type /lobby", "Your bed was destroyed so you are a spectator!");
        SessionLines.enterWorld(this.stats, this.game, 3 * LATER);
        assertGames(0, 1);
    }

    @Test
    void whatIsCreditedAfterTheTeamIsOutBringsNoSecondLoss() {
        start();
        this.game.started(0L);
        this.game.teams(true, "Yellow", 0L);
        this.stats.follow(this.game, 0L);
        feed("Me was killed by Klaus. FINAL KILL!", "TEAM ELIMINATED > Yellow Team has been eliminated!");
        assertGames(0, 1);

        feed("Hans was knocked into the void by Me.", "Peter was killed by Me. FINAL KILL!",
                "BED DESTRUCTION > Red Bed was broken by Me!");
        assertEquals(1, this.stats.getCounts().get(GameResult.KILL));
        assertEquals(1, this.stats.getCounts().get(GameResult.FINAL_KILL));
        assertEquals(1, this.stats.getCounts().get(GameResult.BED_BROKEN));
        end("          Red - Klaus");
        assertGames(0, 1);
        SessionLines.enterWorld(this.stats, this.game, LATER);
        assertGames(0, 1);

        start();
        end("          Pink - Me, Hans");
        assertGames(1, 1);
    }

    @Test
    void anEndNobodyHadAKillInIsNoNewGameAfterTheTeamIsOut() {
        start();
        this.game.teams(true, "Yellow", 0L);
        this.stats.follow(this.game, 0L);
        feed("TEAM ELIMINATED > Yellow Team has been eliminated!");
        feed(BAR, "§f§l              Bed Wars", "", "          Red - Klaus", "", BAR);
        SessionLines.enterWorld(this.stats, this.game, LATER);
        assertGames(0, 1);
    }

    @Test
    void theOwnFinalDeathAfterTheTeamIsOutBringsNoSecondLoss() {
        start();
        this.game.teams(true, "Yellow", 0L);
        this.stats.follow(this.game, 0L);
        feed("TEAM ELIMINATED > Yellow Team has been eliminated!", "Me was killed by Klaus. FINAL KILL!");
        assertTrue(this.stats.isOut());
        SessionLines.enterWorld(this.stats, this.game, LATER);
        assertGames(0, 1);
        assertEquals(1, this.stats.getCounts().get(GameResult.FINAL_DEATH));
    }

    @Test
    void aLateKillInAnUnratedGameDoesNotCount() {
        start();
        this.game.teams(true, "Yellow", 0L);
        this.stats.follow(this.game, 0L);
        feed("No stats will be affected in this round!", "Hans was killed by Me.");
        feed("TEAM ELIMINATED > Yellow Team has been eliminated!", "Hans was knocked into the void by Me.");
        end("          Red - Klaus");
        assertEquals(0, this.stats.getCounts().get(GameResult.KILL));
        assertGames(0, 0);
    }

    @Test
    void theLossIsStillTakenBackAfterALateKill() {
        start();
        this.game.started(0L);
        this.game.teams(true, "Yellow", 0L);
        this.stats.follow(this.game, 0L);
        feed("TEAM ELIMINATED > Yellow Team has been eliminated!", "Hans was knocked into the void by Me.");
        assertGames(0, 1);

        SessionLines.enterWorld(this.stats, this.game, LATER);
        feed("To leave Bed Wars, type /lobby");
        assertGames(0, 0);
        end("          Red - Klaus");
        assertGames(0, 1);
    }

    @Test
    void anotherGameKeepsTheLossOfTheOneBefore() {
        start();
        feed("Me was killed by Klaus. FINAL KILL!");
        SessionLines.enterWorld(this.stats, this.game, LATER);
        start();
        end("          Pink - Me, Hans");
        assertGames(1, 1);
    }

    @Test
    void spectatingIsNoLoss() {
        end("          Red - Klaus");
        assertGames(0, 0);

        start();
        SessionLines.enterWorld(this.stats, this.game, LATER);
        end("          Red - Klaus");
        assertGames(0, 1);
    }

    @Test
    void leavingIsALossUntilThePlayerComesBack() {
        start();
        SessionLines.enterWorld(this.stats, this.game, LATER);
        assertGames(0, 1);
        SessionLines.enterWorld(this.stats, this.game, 2 * LATER);
        feed("To leave Bed Wars, type /lobby", "You will respawn in 10 seconds!");
        assertGames(0, 0);

        SessionLines.enterWorld(this.stats, this.game, 3 * LATER);
        assertGames(0, 1);
        SessionLines.enterWorld(this.stats, this.game, 4 * LATER);
        feed("To leave Bed Wars, type /lobby");
        end("          Red - Klaus");
        SessionLines.enterWorld(this.stats, this.game, 5 * LATER);
        assertGames(0, 1);
    }

    @Test
    void leavingIsNoLossOnceTheGameIsOver() {
        start();
        end("          Pink - Me, Hans");
        feed("Hans was killed by Me. FINAL KILL!");
        SessionLines.enterWorld(this.stats, this.game, LATER);
        assertGames(1, 0);

        start();
        feed(BAR, "              Bed Wars", "", "an end without any killer", BAR);
        SessionLines.enterWorld(this.stats, this.game, 2 * LATER);
        assertGames(1, 0);
    }

    @Test
    void aBannerInALobbyOrAGameNotFollowedToItsEndIsNoLoss() {
        start();
        this.stats.mayBeOver();
        SessionLines.enterWorld(this.stats, this.game, LATER);
        assertGames(0, 0);
    }

    @Test
    void aPrivateGameThatIsLeftAndRejoinedStaysUncounted() {
        start();
        feed("Hans has enabled private game modifiers!");
        SessionLines.enterWorld(this.stats, this.game, LATER);
        SessionLines.enterWorld(this.stats, this.game, 2 * LATER);
        feed("To leave Bed Wars, type /lobby", "Hans was killed by Me. FINAL KILL!");
        SessionLines.enterWorld(this.stats, this.game, 3 * LATER);
        assertGames(0, 0);
        assertEquals(0, this.stats.getCounts().get(GameResult.FINAL_KILL));
    }

    /** What an earlier run of Minecraft counted is not known here, only in the file. */
    @Test
    void theFirstGameSettlesTheLossOfAnEarlierRun() {
        java.util.List<String> told = new java.util.ArrayList<>();
        class Told implements SessionStats.Sink {
            @Override
            public void add(GameResult result, int count, long now) {
                told.add(result + " " + count);
            }

            @Override
            public void left(int count, long at) {
                told.add("left " + count);
            }

            @Override
            public void settleLeft(boolean cameBack) {
                told.add("settle " + cameBack);
            }
        }

        SessionStats session = new BedwarsSession(0L, new Told());
        SessionLines.feed(session, 0L, "To leave Bed Wars, type /lobby");
        session.leave(1L);
        SessionLines.feed(session, 2L, "To leave Bed Wars, type /lobby");
        session.leave(3L);
        SessionLines.feed(session, 4L, "Hans was killed by Me. FINAL KILL!");
        assertEquals(java.util.Arrays.asList("settle true", "LOSS 1", "left 1", "LOSS -1", "left -1", "LOSS 1", "left 1",
                "left -1", "FINAL_KILL 1"), told);
    }

    @Test
    void theWorldChangeAtTheStartKeepsTheGame() {
        start();
        SessionLines.enterWorld(this.stats, this.game, 1_000L);
        end("          Red - Klaus");
        assertGames(0, 1);
    }

    @Test
    void followsTheNick() {
        SessionStats.offerNick("§aYou are now nicked as Sneaky!");
        feed("Hans was killed by Sneaky. FINAL KILL!");
        SessionStats.offerNick("§aYour nick has been reset!");
        feed("Hans was killed by Sneaky. FINAL KILL!");
        assertEquals(1, this.stats.getCounts().get(GameResult.FINAL_KILL));
    }

    @Test
    void writesTheDuration() {
        assertEquals("0m", this.stats.duration(0L));
        assertEquals("45m", this.stats.duration(45 * 60_000L));
        assertEquals("2h 5m", this.stats.duration(125 * 60_000L));
    }
}
