package tabstats.util;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** What the tests of the sessions share. */
final class SessionLines {
    static final String BAR = "§a§l▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬▬";

    private SessionLines() {
    }

    /** Chat lines arriving at one moment, for a player called Me. */
    static void feed(SessionStats stats, long now, String... lines) {
        for (String line : lines) {
            stats.offer(line, "Me", now);
        }
    }

    static void assertCounts(GameCounts counts, int wins, int losses, int kills, int deaths) {
        assertEquals(wins, counts.get(GameResult.WIN), "wins");
        assertEquals(losses, counts.get(GameResult.LOSS), "losses");
        assertEquals(kills, counts.get(GameResult.KILL), "kills");
        assertEquals(deaths, counts.get(GameResult.DEATH), "deaths");
    }
}
