package tabstats.command;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.config.TestConfig;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.api.stats.Stat;
import tabstats.util.ChatColor;
import tabstats.util.Gamemodes;
import tabstats.util.StatFormatting;

import java.nio.file.Path;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class GameStatsCommandTest {
    @Test
    void everyGamemodeHasItsCommand() {
        assertEquals("bw", GameStatsCommand.of(Gamemodes.BEDWARS).getName());
        assertEquals("sw", GameStatsCommand.of(Gamemodes.SKYWARS).getName());
        assertEquals("duels", GameStatsCommand.of(Gamemodes.DUELS).getName());
        assertNull(GameStatsCommand.of(null));
    }

    @Test
    void aMissingTitleIsNotShownAsStillLoading(@TempDir Path folder) {
        try (TestConfig ignored = new TestConfig(folder.resolve("config.json").toFile())) {
            JsonObject whole = new JsonParser().parse(
                    "{\"player\":{\"stats\":{\"Duels\":{\"wins\":5,\"losses\":3}}}}").getAsJsonObject();
            HPlayer player = HPlayer.fromApi(UUID.randomUUID(), "Hans", whole);

            List<Stat> picked = new GameStatsCommand("duels", "Duels").pick(player, Collections.singletonList("TITLE"));
            assertEquals("-", ChatColor.stripColor(StatFormatting.valueOf(picked.get(0))));
        }
    }
}
