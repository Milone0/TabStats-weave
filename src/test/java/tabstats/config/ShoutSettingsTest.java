package tabstats.config;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import tabstats.util.Gamemodes;

import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShoutSettingsTest {

    private static Map<String, Double> stats(Object... pairs) {
        Map<String, Double> values = new HashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            values.put((String) pairs[i], ((Number) pairs[i + 1]).doubleValue());
        }
        return values;
    }

    private static ShoutSettings withRules() {
        ShoutSettings settings = new ShoutSettings();
        settings.setMinimum(Gamemodes.BEDWARS, "STAR", 400.0);
        settings.setMinimum(Gamemodes.BEDWARS, "FKDR", 3.0);
        return settings;
    }

    @Test
    void anyRuleIsEnoughByDefault() {
        ShoutSettings settings = withRules();
        assertTrue(settings.isGood(Gamemodes.BEDWARS, stats("STAR", 500, "FKDR", 1), false));
        assertTrue(settings.isGood(Gamemodes.BEDWARS, stats("STAR", 100, "FKDR", 3), false));
        assertFalse(settings.isGood(Gamemodes.BEDWARS, stats("STAR", 100, "FKDR", 2.99), false));
    }

    @Test
    void matchAllNeedsEveryRule() {
        ShoutSettings settings = withRules();
        settings.setMatchAll(true);
        assertFalse(settings.isGood(Gamemodes.BEDWARS, stats("STAR", 500, "FKDR", 1), false));
        assertTrue(settings.isGood(Gamemodes.BEDWARS, stats("STAR", 500, "FKDR", 4), false));
        assertFalse(settings.isGood(Gamemodes.BEDWARS, stats("STAR", 500), false), "a missing stat does not meet its rule");
    }

    @Test
    void flaggedPlayersPassUnlessThatIsSwitchedOff() {
        ShoutSettings settings = withRules();
        assertTrue(settings.isGood(Gamemodes.BEDWARS, stats(), true));
        settings.setAlwaysShowFlagged(false);
        assertFalse(settings.isGood(Gamemodes.BEDWARS, stats(), true));
    }

    @Test
    void withoutRulesEveryoneIsGood() {
        ShoutSettings settings = new ShoutSettings();
        for (String stat : ShoutSettings.ruleStats(Gamemodes.BEDWARS)) {
            settings.setMinimum(Gamemodes.BEDWARS, stat, null);
        }
        assertTrue(settings.isGood(Gamemodes.BEDWARS, stats(), false));
    }

    @Test
    void roundTripsThroughJson() {
        ShoutSettings original = new ShoutSettings();
        original.setAutoShout(true);
        original.setAutoShoutInSolo(true);
        original.setMatchAll(true);
        original.setMinimum(Gamemodes.BEDWARS, "STAR", null);
        original.setMinimum(Gamemodes.BEDWARS, "WLR", 2.5);

        Gson gson = new Gson();
        JsonObject json = gson.toJsonTree(original.toSerializable()).getAsJsonObject();
        ShoutSettings loaded = new ShoutSettings();
        loaded.loadFrom(json);

        assertTrue(loaded.isAutoShout());
        assertTrue(loaded.isAutoShoutInSolo());
        assertTrue(loaded.isMatchAll());
        assertNull(loaded.getMinimum(Gamemodes.BEDWARS, "STAR"), "a removed rule stays removed");
        assertEquals(2.5, loaded.getMinimum(Gamemodes.BEDWARS, "wlr"));
        assertEquals(3.0, loaded.getMinimum(Gamemodes.BEDWARS, "FKDR"));
    }

    @Test
    void autoShoutStaysOutOfSoloInAnOlderConfig() {
        JsonObject json = new JsonObject();
        json.addProperty("AutoShout", true);
        ShoutSettings settings = new ShoutSettings();
        settings.loadFrom(json);

        assertTrue(settings.isAutoShout());
        assertFalse(settings.isAutoShoutInSolo());
    }

    @Test
    void onlyCheaterAndSniperTagsCountByDefault() {
        ShoutSettings settings = new ShoutSettings();
        assertFalse(settings.isAutoTaggedOnly());
        assertTrue(settings.hasAutoTag(EnumSet.of(TagKind.CAUTION, TagKind.SNIPER)));
        assertFalse(settings.hasAutoTag(EnumSet.of(TagKind.CAUTION, TagKind.ACCOUNT, TagKind.OTHER)));
        assertFalse(settings.hasAutoTag(EnumSet.noneOf(TagKind.class)));
    }

    @Test
    void theChosenTagsAreStored() {
        ShoutSettings original = new ShoutSettings();
        original.setAutoTaggedOnly(true);
        for (TagKind kind : TagKind.values()) {
            original.setAutoTag(kind, kind == TagKind.CAUTION);
        }

        ShoutSettings loaded = new ShoutSettings();
        loaded.loadFrom(new Gson().toJsonTree(original.toSerializable()).getAsJsonObject());

        assertTrue(loaded.isAutoTaggedOnly());
        for (TagKind kind : TagKind.values()) {
            assertEquals(kind == TagKind.CAUTION, loaded.isAutoTag(kind), kind.name());
        }
    }

    @Test
    void aMissingSectionKeepsTheDefaults() {
        ShoutSettings settings = new ShoutSettings();
        settings.loadFrom(null);
        assertFalse(settings.isAutoShout());
        assertEquals(400.0, settings.getMinimum(Gamemodes.BEDWARS, "STAR"));
    }

    @Test
    void everyGamemodeHasItsOwnRules() {
        ShoutSettings original = new ShoutSettings();
        original.setMinimum(Gamemodes.SKYWARS, "KDR", 5.0);
        original.setMinimum(Gamemodes.SKYWARS, "STAR", null);
        assertFalse(original.isGood(Gamemodes.SKYWARS, stats("KDR", 4, "STAR", 400), false));
        assertTrue(original.isGood(Gamemodes.BEDWARS, stats("KDR", 4, "STAR", 400), false));

        ShoutSettings loaded = new ShoutSettings();
        loaded.loadFrom(new Gson().toJsonTree(original.toSerializable()).getAsJsonObject());
        assertEquals(5.0, loaded.getMinimum(Gamemodes.SKYWARS, "KDR"));
        assertNull(loaded.getMinimum(Gamemodes.SKYWARS, "STAR"));
        assertEquals(400.0, loaded.getMinimum(Gamemodes.BEDWARS, "STAR"));
    }

    @Test
    void anOlderConfigKeepsItsBedWarsRules() {
        JsonObject minimums = new JsonObject();
        minimums.addProperty("WLR", 7);
        JsonObject json = new JsonObject();
        json.add("Minimums", minimums);
        ShoutSettings settings = new ShoutSettings();
        settings.loadFrom(json);

        assertEquals(7.0, settings.getMinimum(Gamemodes.BEDWARS, "WLR"));
        assertNull(settings.getMinimum(Gamemodes.BEDWARS, "STAR"));
        assertEquals(3.0, settings.getMinimum(Gamemodes.SKYWARS, "KDR"), "the others start with their defaults");
    }
}
