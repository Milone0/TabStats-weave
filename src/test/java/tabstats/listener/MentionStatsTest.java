package tabstats.listener;

import org.junit.jupiter.api.Test;
import tabstats.util.Gamemodes;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MentionStatsTest {
    @Test
    void aPlayerIsNotShownAgainRightAway() {
        MentionStats mentions = new MentionStats();
        long soon = MentionStats.AGAIN_MS - 1L;
        assertTrue(mentions.isDue(Gamemodes.BEDWARS, "Hans", 0L));
        assertFalse(mentions.isDue(Gamemodes.BEDWARS, "hans", soon));
        assertTrue(mentions.isDue(Gamemodes.BEDWARS, "Klaus", soon));
        assertTrue(mentions.isDue(Gamemodes.DUELS, "Hans", soon), "other stats");
        assertTrue(mentions.isDue(Gamemodes.BEDWARS, "Hans", MentionStats.AGAIN_MS));
    }
}
