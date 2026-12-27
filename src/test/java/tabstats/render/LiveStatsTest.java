package tabstats.render;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.scoreboard.IScoreObjectiveCriteria;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.Scoreboard;
import org.junit.jupiter.api.Test;
import tabstats.config.StatColumnLayout;
import tabstats.playerapi.api.stats.Stat;
import tabstats.util.ChatColor;
import tabstats.util.StatFormatting;

import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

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

    @Test
    void healthIsLeftOutUntilTheGameStarts() {
        List<StatColumnLayout.Column> columns = new StatColumnLayout().getColumns("BEDWARS");
        assertTrue(columns.stream().anyMatch(column -> StatColumnLayout.HP.equals(column.getKey())));
        assertEquals(columns, LiveStats.shown(columns, false));

        List<StatColumnLayout.Column> preGame = LiveStats.shown(columns, true);
        assertEquals(columns.size() - 1, preGame.size());
        assertTrue(preGame.stream().noneMatch(column -> StatColumnLayout.HP.equals(column.getKey())));
        assertNull(LiveStats.shown(null, true));
    }

    @Test
    void aScoreThatOnlyReadingItCreatedIsNoHealth() {
        Scoreboard scoreboard = new Scoreboard();
        ScoreObjective objective = scoreboard.addScoreObjective("health", IScoreObjectiveCriteria.DUMMY);
        LiveStats live = new LiveStats(true, false, false, false, null, scoreboard, objective);
        NetworkPlayerInfo hans = new NetworkPlayerInfo(new GameProfile(UUID.randomUUID(), "Hans"));

        // What drawing the tab does
        assertEquals(0, scoreboard.getValueFromObjective("Hans", objective).getScorePoints());
        assertTrue(live.addTo(Collections.<String, Stat>emptyMap(), hans, null, null).isEmpty());

        scoreboard.getValueFromObjective("Hans", objective).setScorePoints(20);
        Stat health = live.addTo(Collections.<String, Stat>emptyMap(), hans, null, null).get(StatColumnLayout.HP);
        assertEquals(ChatColor.GREEN + "20", StatFormatting.valueOf(health));
    }
}
