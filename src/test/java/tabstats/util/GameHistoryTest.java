package tabstats.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GameHistoryTest {
    /** A Thursday; its week began on Monday the 21st. */
    private static final String TODAY = "2026-12-24";

    @TempDir
    Path folder;

    private final List<Runnable> scheduled = new ArrayList<>();
    private File file;
    private GameHistory history;

    @BeforeEach
    void open() {
        this.file = this.folder.resolve("bedwars-history.json").toFile();
        this.history = reopened();
    }

    private GameHistory reopened() {
        return new GameHistory(this.file, this.scheduled::add);
    }

    private static long noon(String day) {
        return LocalDate.parse(day).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private void win(String day) {
        this.history.add("me", GameResult.WIN, 1, noon(day));
    }

    private static GameHistory.Total total(GameHistory history, GameHistory.Period period) throws IOException {
        return history.total("me", period, noon(TODAY));
    }

    private static int wins(GameHistory history, GameHistory.Period period) throws IOException {
        return total(history, period).getCounts().get(GameResult.WIN);
    }

    @Test
    void theWeekStartsOnMondayAndTheMonthOnTheFirst() throws IOException {
        win("2026-11-30");
        win("2026-12-01");
        win("2026-12-20");
        win("2026-12-21");
        win(TODAY);
        assertEquals(2, wins(this.history, GameHistory.Period.WEEK));
        assertEquals(4, wins(this.history, GameHistory.Period.MONTH));
        assertEquals(LocalDate.parse("2026-12-21"), total(this.history, GameHistory.Period.WEEK).getSince());
        assertTrue(total(this.history, GameHistory.Period.MONTH).isComplete());
    }

    @Test
    void aWeekCanReachIntoThePreviousMonth() {
        assertEquals(LocalDate.parse("2026-11-30"),
                GameHistory.Period.WEEK.firstDay(LocalDate.parse("2026-12-02")));
    }

    @Test
    void saysWhenCountingBeganInsideThePeriod() throws IOException {
        win("2026-12-22");
        GameHistory.Total week = total(this.history, GameHistory.Period.WEEK);
        assertFalse(week.isComplete());
        assertEquals(LocalDate.parse("2026-12-22"), week.getSince());
    }

    @Test
    void survivesARestartAndCountsNothingTwice() throws IOException {
        win(TODAY);
        win(TODAY);
        assertEquals(1, this.scheduled.size());
        this.scheduled.get(0).run();
        this.history.save();
        assertEquals(2, wins(this.history, GameHistory.Period.WEEK));
        assertEquals(2, wins(reopened(), GameHistory.Period.WEEK));

        win(TODAY);
        assertEquals(2, this.scheduled.size());
        assertEquals(3, wins(this.history, GameHistory.Period.WEEK));
    }

    @Test
    void twoGamesAtOnceKeepEachOthersCounts() throws IOException {
        GameHistory other = reopened();
        win(TODAY);
        other.add("me", GameResult.WIN, 1, noon(TODAY));
        other.add("alt", GameResult.WIN, 1, noon(TODAY));
        this.history.save();
        other.save();
        assertEquals(2, wins(reopened(), GameHistory.Period.WEEK));
    }

    @Test
    void movesABrokenFileAside() throws IOException {
        Files.write(this.file.toPath(), "{broken".getBytes(StandardCharsets.UTF_8));
        win(TODAY);
        this.history.save();
        assertEquals(1, wins(reopened(), GameHistory.Period.WEEK));
        assertTrue(new File(this.file.getPath() + ".unreadable").exists());
    }

    @Test
    void aFailedSaveIsMadeUpFor() throws IOException {
        /* A folder in the file's place can be neither read nor replaced. */
        assertTrue(this.file.mkdir());
        win(TODAY);
        this.history.save();
        assertTrue(this.file.delete());
        this.history.save();
        assertEquals(1, wins(reopened(), GameHistory.Period.WEEK));
    }

    @Test
    void theSessionPassesItsResultsOnAndAResetLeavesThemAlone() throws IOException {
        SessionStats session = new BedwarsSession(0L, (result, count, now) -> this.history.add("me", result, count, now));
        session.offer("Hans was killed by Me. FINAL KILL!", "Me", noon(TODAY));
        session.reset(noon(TODAY));
        assertEquals(0, session.getCounts().get(GameResult.FINAL_KILL));
        assertEquals(1, total(this.history, GameHistory.Period.WEEK).getCounts().get(GameResult.FINAL_KILL));
    }

    @Test
    void closingTheGameAfterTheDeathSavesTheLoss() throws IOException {
        long now = noon(TODAY);
        SessionStats session = new SkywarsSession(now, (result, count, at) -> this.history.add("me", result, count, at));
        SessionLines.feed(session, now, "Cages opened! FIGHT!", "Me fell into the void.");

        this.history.close(session, now);

        GameCounts saved = total(reopened(), GameHistory.Period.WEEK).getCounts();
        assertEquals(1, saved.get(GameResult.DEATH));
        assertEquals(1, saved.get(GameResult.LOSS));
    }

    @Test
    void savesAtTheSameMomentLoseNothingAndCountNothingTwice() throws Exception {
        int games = 6;
        int rounds = 20;
        List<Thread> threads = new ArrayList<>();
        for (int i = 0; i < games; i++) {
            GameHistory game = new GameHistory(this.file, save -> { });
            Thread thread = new Thread(() -> {
                for (int round = 0; round < rounds; round++) {
                    game.add("me", GameResult.WIN, 1, noon(TODAY));
                    game.save();
                }
            });
            threads.add(thread);
            thread.start();
        }
        for (Thread thread : threads) {
            thread.join();
        }
        assertEquals(games * rounds, wins(reopened(), GameHistory.Period.WEEK));
    }

    @Test
    void aSaveWaitsForAnotherGameThatIsAtTheFile() throws Exception {
        File ready = this.folder.resolve("ready").toFile();
        Process other = new ProcessBuilder(System.getProperty("java.home") + "/bin/java", "-cp",
                System.getProperty("java.class.path"), LockHolder.class.getName(),
                this.file.getPath(), ready.getPath()).start();
        try {
            for (int i = 0; i < 1000 && !ready.exists(); i++) {
                Thread.sleep(20L);
            }
            assertTrue(ready.exists());
            win(TODAY);
            this.history.save();
            // One from here, and the one the other game wrote just before it let go
            assertEquals(2, wins(reopened(), GameHistory.Period.WEEK));
        } finally {
            other.destroy();
        }
    }

    /** Another game half way through a save: it has read the file, and writes it a moment later. */
    static final class LockHolder {
        public static void main(String[] args) throws Exception {
            File file = new File(args[0]);
            try (java.nio.channels.FileChannel channel = java.nio.channels.FileChannel.open(new File(args[0] + ".lock").toPath(),
                    java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.WRITE)) {
                channel.lock();
                assertTrue(new File(args[1]).createNewFile());
                Thread.sleep(500L);
                Files.write(file.toPath(), ("{\"me\":{\"" + TODAY + "\":{\"WIN\":1}}}").getBytes(StandardCharsets.UTF_8));
            }
        }
    }

    @Test
    void aMistypedDayOrAMissingValueDoesNotStopTheRest() throws IOException {
        Files.write(this.file.toPath(), ("{\"me\":{\"2026-9-3\":{\"WIN\":5},\"zzz\":{\"WIN\":7},\"2026-12-22\":null,"
                + "\"" + TODAY + "\":{\"WIN\":1,\"LOSS\":null}},\"alt\":null}").getBytes(StandardCharsets.UTF_8));
        assertEquals(1, wins(this.history, GameHistory.Period.WEEK));
        win(TODAY);
        this.history.save();
        assertEquals(2, wins(reopened(), GameHistory.Period.MONTH));
    }
}
