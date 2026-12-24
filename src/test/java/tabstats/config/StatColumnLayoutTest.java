package tabstats.config;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import tabstats.playerapi.api.stats.Stat;
import tabstats.playerapi.api.stats.StatString;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatColumnLayoutTest {
    private static final List<String> BEDWARS_DEFAULTS =
            Arrays.asList("TAG", "STAR", "WS", "FKDR", "FINALS", "WLR", "WINS", "BBLR", "HP", "PING", "SEEN");

    private static List<String> keys(List<StatColumnLayout.Column> columns) {
        List<String> keys = new ArrayList<>();
        for (StatColumnLayout.Column column : columns) {
            keys.add(column.getKey());
        }
        return keys;
    }

    private static List<String> names(List<Stat> stats) {
        List<String> names = new ArrayList<>();
        for (Stat stat : stats) {
            names.add(stat.getStatName());
        }
        return names;
    }

    private static List<Stat> stats(String... names) {
        List<Stat> stats = new ArrayList<>();
        for (String name : names) {
            stats.add(new StatString(name, "1"));
        }
        return stats;
    }

    private static JsonObject json(String text) {
        return new JsonParser().parse(text).getAsJsonObject();
    }

    @Test
    void aFreshLayoutShowsEveryDefaultColumnButPingAndSeen() {
        StatColumnLayout layout = new StatColumnLayout();

        List<StatColumnLayout.Column> columns = layout.getColumns("BEDWARS");
        assertEquals(BEDWARS_DEFAULTS, keys(columns));
        for (StatColumnLayout.Column column : columns) {
            assertEquals(!Arrays.asList("PING", "SEEN").contains(column.getKey()), column.isEnabled(), column.getKey());
        }
    }

    @Test
    void theGamemodeIsMatchedWhateverItsSpelling() {
        StatColumnLayout layout = new StatColumnLayout();

        assertSame(layout.getColumns("BEDWARS"), layout.getColumns(" bedwars "));
    }

    @Test
    void movingAndTogglingStayInsideTheList() {
        StatColumnLayout layout = new StatColumnLayout();

        assertFalse(layout.moveUp("BEDWARS", 0));
        assertFalse(layout.moveDown("BEDWARS", BEDWARS_DEFAULTS.size() - 1));
        assertFalse(layout.toggle("BEDWARS", -1));
        assertFalse(layout.toggle("BEDWARS", BEDWARS_DEFAULTS.size()));
        assertEquals(BEDWARS_DEFAULTS, keys(layout.getColumns("BEDWARS")));

        assertTrue(layout.moveUp("BEDWARS", 1));
        assertTrue(layout.moveDown("BEDWARS", 2));
        assertEquals(Arrays.asList("STAR", "TAG", "FKDR", "WS", "FINALS", "WLR", "WINS", "BBLR", "HP", "PING", "SEEN"),
                keys(layout.getColumns("BEDWARS")));

        assertTrue(layout.toggle("BEDWARS", 0));
        assertFalse(layout.getColumns("BEDWARS").get(0).isEnabled());
    }

    @Test
    void applyOrdersFiltersAndKeepsUnknownStats() {
        StatColumnLayout layout = new StatColumnLayout();
        layout.moveUp("BEDWARS", 2);  // WS in front of STAR
        layout.toggle("BEDWARS", 3);  // FKDR hidden

        List<Stat> applied = layout.apply(stats("STAR", "FKDR", "ws", "EXTRA"), "BEDWARS");

        assertEquals(Arrays.asList("ws", "STAR", "EXTRA"), names(applied));
    }

    @Test
    void applyLeavesAnEmptyListAlone() {
        StatColumnLayout layout = new StatColumnLayout();

        assertTrue(layout.apply(null, "BEDWARS").isEmpty());
        assertTrue(layout.apply(new ArrayList<Stat>(), "BEDWARS").isEmpty());
    }

    @Test
    void resetPutsTheDefaultsBack() {
        StatColumnLayout layout = new StatColumnLayout();
        layout.moveUp("BEDWARS", 3);
        layout.toggle("BEDWARS", 0);

        layout.toggle("BEDWARS", BEDWARS_DEFAULTS.indexOf("PING"));

        layout.resetToDefaults("BEDWARS");

        assertEquals(BEDWARS_DEFAULTS, keys(layout.getColumns("BEDWARS")));
        assertTrue(layout.getColumns("BEDWARS").get(0).isEnabled());
        assertFalse(layout.getColumns("BEDWARS").get(BEDWARS_DEFAULTS.indexOf("PING")).isEnabled());
        assertFalse(layout.getColumns("BEDWARS").get(BEDWARS_DEFAULTS.indexOf("SEEN")).isEnabled());
    }

    @Test
    void aStoredLayoutKeepsItsOrderAndGainsNewDefaults() {
        StatColumnLayout layout = new StatColumnLayout();
        layout.loadFrom(json("{\"bedwars\":["
                + "{\"name\":\"WINS\",\"enabled\":false},"
                + "\"fkdr\","
                + "{\"name\":\"wins\"},"
                + "{\"enabled\":true},"
                + "{\"name\":\"  \"},"
                + "null,"
                + "[]"
                + "]}"));

        List<StatColumnLayout.Column> columns = layout.getColumns("BEDWARS");
        assertEquals(Arrays.asList("WINS", "FKDR", "TAG", "STAR", "WS", "FINALS", "WLR", "BBLR", "HP", "PING", "SEEN"), keys(columns));
        assertFalse(columns.get(0).isEnabled());
        assertTrue(columns.get(1).isEnabled(), "a bare string counts as shown");
    }

    @Test
    void whatIsSavedLoadsBackUnchanged() {
        StatColumnLayout saved = new StatColumnLayout();
        saved.moveDown("DUELS", 0);
        saved.toggle("DUELS", 2);
        saved.toggle("SKYWARS", 4);

        StatColumnLayout loaded = new StatColumnLayout();
        loaded.loadFrom(new Gson().toJsonTree(saved.toSerializable()).getAsJsonObject());

        for (String gamemode : StatColumnLayout.GAMEMODES) {
            List<StatColumnLayout.Column> before = saved.getColumns(gamemode);
            List<StatColumnLayout.Column> after = loaded.getColumns(gamemode);
            assertEquals(keys(before), keys(after), gamemode);
            for (int i = 0; i < before.size(); i++) {
                assertEquals(before.get(i).isEnabled(), after.get(i).isEnabled(), gamemode + " " + before.get(i).getKey());
            }
        }
    }

    @Test
    void everyGamemodeOffersTheLiveColumns() {
        StatColumnLayout layout = new StatColumnLayout();

        for (String gamemode : StatColumnLayout.GAMEMODES) {
            List<String> keys = keys(layout.getColumns(gamemode));
            assertTrue(keys.contains("HP"), gamemode);
            assertTrue(keys.contains("PING"), gamemode);
            assertTrue(keys.contains("SEEN"), gamemode);
        }

        assertTrue(StatColumnLayout.isLive(" hp "));
        assertTrue(StatColumnLayout.isLive("Ping"));
        assertFalse(StatColumnLayout.isLive("FKDR"));
    }

    @Test
    void theHpColumnCanBeMovedAndSwitchedOffLikeAnyOther() {
        StatColumnLayout layout = new StatColumnLayout();
        int hp = keys(layout.getColumns("SKYWARS")).indexOf("HP");

        assertTrue(layout.moveUp("SKYWARS", hp));
        assertTrue(layout.toggle("SKYWARS", hp - 1));

        StatColumnLayout loaded = new StatColumnLayout();
        loaded.loadFrom(new Gson().toJsonTree(layout.toSerializable()).getAsJsonObject());
        StatColumnLayout.Column moved = loaded.getColumns("SKYWARS").get(hp - 1);
        assertEquals("HP", moved.getKey());
        assertFalse(moved.isEnabled());
    }

    @Test
    void pingStaysOnOnceSwitchedOn() {
        StatColumnLayout layout = new StatColumnLayout();
        int ping = keys(layout.getColumns("BEDWARS")).indexOf("PING");
        assertTrue(layout.toggle("BEDWARS", ping));

        StatColumnLayout loaded = new StatColumnLayout();
        loaded.loadFrom(new Gson().toJsonTree(layout.toSerializable()).getAsJsonObject());

        assertTrue(loaded.getColumns("BEDWARS").get(ping).isEnabled());
    }

    @Test
    void applyIgnoresLiveColumnsThatHaveNoStat() {
        StatColumnLayout layout = new StatColumnLayout();

        assertEquals(Arrays.asList("STAR", "FKDR"), names(layout.apply(stats("FKDR", "STAR"), "BEDWARS")));
    }

    @Test
    void aMissingLayoutFallsBackToTheDefaults() {
        StatColumnLayout layout = new StatColumnLayout();
        layout.moveUp("BEDWARS", 1);

        layout.loadFrom(null);

        assertEquals(BEDWARS_DEFAULTS, keys(layout.getColumns("BEDWARS")));
    }

    @Test
    void sortingStartsByNameAndCyclesThroughTheNumberColumnsOnly() {
        StatColumnLayout layout = new StatColumnLayout();
        assertNull(layout.getSortKey("BEDWARS"));
        // Hidden, PING and SEEN would have nothing to sort by
        layout.getColumns("BEDWARS").forEach(column -> column.setEnabled(true));

        List<String> seen = new ArrayList<>();
        for (int i = 0; i < BEDWARS_DEFAULTS.size(); i++) {
            layout.cycleSort("BEDWARS");
            seen.add(layout.getSortKey("BEDWARS"));
        }

        // TAG holds text, so it is skipped; after the last column it is back to by name
        assertEquals(Arrays.asList("STAR", "WS", "FKDR", "FINALS", "WLR", "WINS", "BBLR", "HP", "PING", "SEEN", null), seen);
    }

    @Test
    void theSortColumnIsKeptPerGamemodeAndSavedWithTheConfig() {
        StatColumnLayout layout = new StatColumnLayout();
        layout.cycleSort("BEDWARS");
        layout.cycleSort("BEDWARS");
        layout.cycleSort("BEDWARS");

        StatColumnLayout loaded = new StatColumnLayout();
        loaded.loadSortFrom(new Gson().toJsonTree(layout.sortToSerializable()).getAsJsonObject());

        assertEquals("FKDR", loaded.getSortKey("BEDWARS"));
        assertNull(loaded.getSortKey("SKYWARS"));
    }

    @Test
    void aStoredSortColumnTheGamemodeDoesNotHaveCountsAsNone() {
        StatColumnLayout layout = new StatColumnLayout();
        layout.loadSortFrom(new JsonParser().parse("{\"BEDWARS\":\"FKDR\",\"DUELS\":\"FKDR\",\"SKYWARS\":\"TAG\"}").getAsJsonObject());

        assertEquals("FKDR", layout.getSortKey("BEDWARS"));
        assertNull(layout.getSortKey("DUELS"));
        assertNull(layout.getSortKey("SKYWARS"));
    }

    @Test
    void resetAlsoSortsByNameAgain() {
        StatColumnLayout layout = new StatColumnLayout();
        layout.cycleSort("BEDWARS");

        layout.resetToDefaults("BEDWARS");

        assertNull(layout.getSortKey("BEDWARS"));
    }

    @Test
    void aHiddenLiveColumnIsNothingToSortBy() {
        StatColumnLayout layout = new StatColumnLayout();
        java.util.Set<String> offered = new java.util.HashSet<>();
        for (layout.cycleSort("BEDWARS"); layout.getSortKey("BEDWARS") != null; layout.cycleSort("BEDWARS")) {
            assertTrue(offered.add(layout.getSortKey("BEDWARS")));
        }
        assertTrue(offered.contains(StatColumnLayout.HP));
        assertFalse(offered.contains(StatColumnLayout.PING), "hidden by default");
        assertFalse(offered.contains(StatColumnLayout.SEEN));
    }

    @Test
    void hidingTheLiveColumnTheTabIsSortedByGoesBackToTheName() {
        StatColumnLayout layout = new StatColumnLayout();
        while (!StatColumnLayout.HP.equals(layout.getSortKey("BEDWARS"))) {
            layout.cycleSort("BEDWARS");
        }
        java.util.List<StatColumnLayout.Column> columns = layout.getColumns("BEDWARS");
        for (int i = 0; i < columns.size(); i++) {
            if (columns.get(i).getKey().equals(StatColumnLayout.HP)) {
                layout.toggle("BEDWARS", i);
            }
        }
        assertNull(layout.getSortKey("BEDWARS"));
    }
}
