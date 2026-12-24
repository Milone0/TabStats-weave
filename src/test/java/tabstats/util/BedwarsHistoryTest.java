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

class BedwarsHistoryTest {
    /** A Thursday; its week began on Monday the 21st. */
    private static final String TODAY = "2026-12-24";

    @TempDir
    Path folder;

    private final List<Runnable> scheduled = new ArrayList<>();
    private File file;
    private BedwarsHistory history;

    @BeforeEach
    void open() {
        this.file = this.folder.resolve("bedwars-history.json").toFile();
        this.history = reopened();
    }

    private BedwarsHistory reopened() {
        return new BedwarsHistory(this.file, this.scheduled::add);
    }

    private static long noon(String day) {
        return LocalDate.parse(day).atTime(12, 0).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
    }

    private void win(String day) {
        this.history.add("me", BedwarsResult.WIN, noon(day));
    }

    private static BedwarsHistory.Total total(BedwarsHistory history, BedwarsHistory.Period period) throws IOException {
        return history.total("me", period, noon(TODAY));
    }

    private static int wins(BedwarsHistory history, BedwarsHistory.Period period) throws IOException {
        return total(history, period).getCounts().get(BedwarsResult.WIN);
    }

    @Test
    void theWeekStartsOnMondayAndTheMonthOnTheFirst() throws IOException {
        win("2026-11-30");
        win("2026-12-01");
        win("2026-12-20");
        win("2026-12-21");
        win(TODAY);
        assertEquals(2, wins(this.history, BedwarsHistory.Period.WEEK));
        assertEquals(4, wins(this.history, BedwarsHistory.Period.MONTH));
        assertEquals(LocalDate.parse("2026-12-21"), total(this.history, BedwarsHistory.Period.WEEK).getSince());
        assertTrue(total(this.history, BedwarsHistory.Period.MONTH).isComplete());
    }

    @Test
    void aWeekCanReachIntoThePreviousMonth() {
        assertEquals(LocalDate.parse("2026-11-30"),
                BedwarsHistory.Period.WEEK.firstDay(LocalDate.parse("2026-12-02")));
    }

    @Test
    void saysWhenCountingBeganInsideThePeriod() throws IOException {
        win("2026-12-22");
        BedwarsHistory.Total week = total(this.history, BedwarsHistory.Period.WEEK);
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
        assertEquals(2, wins(this.history, BedwarsHistory.Period.WEEK));
        assertEquals(2, wins(reopened(), BedwarsHistory.Period.WEEK));

        win(TODAY);
        assertEquals(2, this.scheduled.size());
        assertEquals(3, wins(this.history, BedwarsHistory.Period.WEEK));
    }

    @Test
    void twoGamesAtOnceKeepEachOthersCounts() throws IOException {
        BedwarsHistory other = reopened();
        win(TODAY);
        other.add("me", BedwarsResult.WIN, noon(TODAY));
        other.add("alt", BedwarsResult.WIN, noon(TODAY));
        this.history.save();
        other.save();
        assertEquals(2, wins(reopened(), BedwarsHistory.Period.WEEK));
    }

    @Test
    void movesABrokenFileAside() throws IOException {
        Files.write(this.file.toPath(), "{broken".getBytes(StandardCharsets.UTF_8));
        win(TODAY);
        this.history.save();
        assertEquals(1, wins(reopened(), BedwarsHistory.Period.WEEK));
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
        assertEquals(1, wins(reopened(), BedwarsHistory.Period.WEEK));
    }

    @Test
    void theSessionPassesItsResultsOnAndAResetLeavesThemAlone() throws IOException {
        SessionStats session = new SessionStats(0L, (result, now) -> this.history.add("me", result, now));
        session.offer("Hans was killed by Me. FINAL KILL!", "Me", noon(TODAY));
        session.reset(noon(TODAY));
        assertEquals(0, session.getCounts().get(BedwarsResult.FINAL_KILL));
        assertEquals(1, total(this.history, BedwarsHistory.Period.WEEK).getCounts().get(BedwarsResult.FINAL_KILL));
    }
}
