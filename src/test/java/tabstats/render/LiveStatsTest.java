package tabstats.render;

import org.junit.jupiter.api.Test;
import tabstats.util.ChatColor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class LiveStatsTest {
    @Test
    void healthIsRoundedUpAndColouredByWhatIsLeft() {
        assertEquals(ChatColor.GREEN + "20", LiveStats.healthText(20.0F, 20.0F));
        assertEquals(ChatColor.YELLOW + "15", LiveStats.healthText(15.0F, 20.0F));
        assertEquals(ChatColor.GOLD + "10", LiveStats.healthText(10.0F, 20.0F));
        assertEquals(ChatColor.RED + "1", LiveStats.healthText(0.5F, 20.0F));
        assertEquals(ChatColor.DARK_GRAY + "0", LiveStats.healthText(0.0F, 20.0F));
    }

    @Test
    void pingColoursStartAtTheirBounds() {
        assertEquals(ChatColor.GREEN, LiveStats.pingColor(99));
        assertEquals(ChatColor.DARK_GREEN, LiveStats.pingColor(100));
        assertEquals(ChatColor.YELLOW, LiveStats.pingColor(150));
        assertEquals(ChatColor.GOLD, LiveStats.pingColor(250));
        assertEquals(ChatColor.RED, LiveStats.pingColor(400));
    }

    @Test
    void gamesTogetherShowFromTheSecondOn() {
        assertNull(LiveStats.seenText(1));
        assertEquals(ChatColor.GRAY + "×2", LiveStats.seenText(2));
        assertEquals(ChatColor.GOLD + "×3", LiveStats.seenText(3));
        assertEquals(ChatColor.RED + "×5", LiveStats.seenText(5));
    }
}
