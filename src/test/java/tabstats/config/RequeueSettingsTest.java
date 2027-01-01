package tabstats.config;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.util.Gamemodes;

import java.io.File;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequeueSettingsTest {
    private static final Set<TagKind> NO_TAGS = Collections.emptySet();

    private static Map<String, Double> fkdr(double value) {
        return Collections.singletonMap("FKDR", value);
    }

    @Test
    void theRulesTellWhoIsDodged() {
        RequeueSettings settings = new RequeueSettings();
        assertFalse(settings.isEnabled(), "nobody asked for it yet");
        assertTrue(settings.isDodged(Gamemodes.BEDWARS, fkdr(12), false, NO_TAGS));
        assertFalse(settings.isDodged(Gamemodes.BEDWARS, fkdr(9), false, NO_TAGS));
        assertTrue(settings.isDodged(Gamemodes.BEDWARS, fkdr(1), true, NO_TAGS), "a nick or tag");
        settings.setAlwaysShowFlagged(false);
        assertFalse(settings.isDodged(Gamemodes.BEDWARS, fkdr(1), true, NO_TAGS));
    }

    @Test
    void withoutAnyRuleNotEverybodyIsDodged() {
        RequeueSettings settings = new RequeueSettings();
        settings.setMinimum(Gamemodes.BEDWARS, "FKDR", null);
        assertFalse(settings.isDodged(Gamemodes.BEDWARS, fkdr(50), false, NO_TAGS));
        assertTrue(settings.isDodged(Gamemodes.BEDWARS, fkdr(50), true, NO_TAGS));
    }

    @Test
    void taggedOnlyGoesByTheTagsPicked() {
        RequeueSettings settings = new RequeueSettings();
        settings.setTaggedOnly(true);
        assertFalse(settings.isDodged(Gamemodes.BEDWARS, fkdr(50), true, NO_TAGS));
        assertTrue(settings.isDodged(Gamemodes.BEDWARS, fkdr(0), true, EnumSet.of(TagKind.SNIPER)));
        settings.setAutoTag(TagKind.SNIPER, false);
        assertFalse(settings.isDodged(Gamemodes.BEDWARS, fkdr(0), true, EnumSet.of(TagKind.SNIPER)));
    }

    @Test
    void playersCanBeLeftOut() {
        RequeueSettings settings = new RequeueSettings();
        settings.setEnabled(true);
        settings.setPlayers(false);
        assertFalse(settings.isDodged(Gamemodes.BEDWARS, fkdr(50), true, EnumSet.of(TagKind.SNIPER)));
    }

    private static void assertOn(RequeueSettings settings, boolean all, boolean players, boolean maps) {
        assertEquals(Arrays.asList(all, players, maps),
                Arrays.asList(settings.isEnabled(), settings.isPlayers(), settings.isMaps()));
    }

    @Test
    void switchingAllOffAndOnBringsBackWhatWasOn() {
        RequeueSettings settings = new RequeueSettings();
        assertOn(settings, false, false, false);
        settings.setEnabled(true);
        assertOn(settings, true, true, true);
        settings.setMaps(false);
        settings.setEnabled(false);
        assertOn(settings, false, false, false);
        settings.setEnabled(true);
        assertOn(settings, true, true, false);
    }

    @Test
    void switchingTheLastOneOffSwitchesAllOff() {
        RequeueSettings settings = new RequeueSettings();
        settings.setEnabled(true);
        settings.setPlayers(false);
        settings.setMaps(false);
        assertOn(settings, false, false, false);
        settings.setEnabled(true);
        assertOn(settings, true, false, true);
    }

    @Test
    void switchingOneOnSwitchesOnlyThatOneOn() {
        RequeueSettings settings = new RequeueSettings();
        settings.setPlayers(true);
        assertOn(settings, true, true, false);
        settings.setMaps(true);
        assertOn(settings, true, true, true);
    }

    @Test
    void whatWasOnIsStillKnownAfterARestart(@TempDir Path folder) {
        File file = folder.resolve("config.json").toFile();
        ModConfig config = new ModConfig(file);
        config.init();
        config.getRequeueSettings().setMaps(true);
        config.getRequeueSettings().setEnabled(false);
        config.save();

        ModConfig again = new ModConfig(file);
        again.init();
        assertOn(again.getRequeueSettings(), false, false, false);
        again.getRequeueSettings().setEnabled(true);
        assertOn(again.getRequeueSettings(), true, false, true);
    }

    @Test
    void onWithNeitherInAnOlderConfigIsOff() {
        RequeueSettings settings = new RequeueSettings();
        settings.loadFrom(new JsonParser().parse("{\"Enabled\":true,\"Players\":false,\"Maps\":false}").getAsJsonObject());
        assertOn(settings, false, false, false);
        settings.setEnabled(true);
        assertOn(settings, true, true, true);
    }

    @Test
    void aBlacklistedMapIsLeftHoweverItIsWritten() {
        RequeueSettings settings = new RequeueSettings();
        assertNull(settings.mapReason(Gamemodes.BEDWARS, "Sky Rise", "BEDWARS_EIGHT_TWO"), "nothing is on the list yet");
        settings.setMapBlacklisted(Gamemodes.BEDWARS, " sky rise ", true);
        assertEquals("blacklisted", settings.mapReason(Gamemodes.BEDWARS, "Sky Rise", "BEDWARS_EIGHT_TWO"));
        assertNull(settings.mapReason(Gamemodes.BEDWARS, "Airshow", "BEDWARS_EIGHT_TWO"));
        assertNull(settings.mapReason(Gamemodes.BEDWARS, null, null), "not known yet");

        settings.setEnabled(true);
        settings.setMaps(false);
        assertNull(settings.mapReason(Gamemodes.BEDWARS, "Sky Rise", "BEDWARS_EIGHT_TWO"));
        settings.setMaps(true);
        settings.setMapBlacklisted(Gamemodes.BEDWARS, "Sky Rise", false);
        assertNull(settings.mapReason(Gamemodes.BEDWARS, "Sky Rise", "BEDWARS_EIGHT_TWO"));
        settings.setMapBlacklisted(Gamemodes.BEDWARS, "  ", true);
        assertTrue(settings.getMapBlacklist(Gamemodes.BEDWARS).isEmpty());
    }

    @Test
    void aMapIsBlacklistedInItsOwnGameOnly() {
        RequeueSettings settings = new RequeueSettings();
        settings.setMapBlacklisted(Gamemodes.SKYWARS, "Steampunk", true);
        assertEquals("blacklisted", settings.mapReason(Gamemodes.SKYWARS, "Steampunk", "solo_normal"));
        assertNull(settings.mapReason(Gamemodes.BEDWARS, "Steampunk", "BEDWARS_EIGHT_TWO"));
        assertNull(settings.mapReason(Gamemodes.DUELS, "Steampunk", "DUELS_SW_DUEL"));
        settings.setSlowGenerators(true);
        settings.setMapBlacklisted(Gamemodes.SKYWARS, "Steampunk", false);
        assertNull(settings.mapReason(Gamemodes.SKYWARS, "Steampunk", "solo_normal"));
    }

    @Test
    void slowGeneratorsCountOnlyWhenAskedFor() {
        RequeueSettings settings = new RequeueSettings();
        assertNull(settings.mapReason(Gamemodes.BEDWARS, "Airshow", "BEDWARS_EIGHT_TWO"));
        settings.setSlowGenerators(true);
        assertEquals("slow generators", settings.mapReason(Gamemodes.BEDWARS, "Airshow", "BEDWARS_EIGHT_TWO"));
        assertNull(settings.mapReason(Gamemodes.BEDWARS, "Sky Rise", "BEDWARS_EIGHT_TWO"));
    }

    @Test
    void itIsStoredApartFromTheShout(@TempDir Path folder) {
        File file = folder.resolve("config.json").toFile();
        ModConfig config = new ModConfig(file);
        config.init();
        RequeueSettings settings = config.getRequeueSettings();
        settings.setEnabled(true);
        settings.setTaggedOnly(true);
        settings.setMatchAll(true);
        settings.setAutoTag(TagKind.SNIPER, false);
        settings.setMinimum(Gamemodes.BEDWARS, "FKDR", null);
        settings.setMinimum(Gamemodes.DUELS, "WS", 7.0);
        settings.setPlayers(false);
        settings.setSlowGenerators(true);
        settings.setMapBlacklisted(Gamemodes.BEDWARS, "Santa's Rush", true);
        settings.setMapBlacklisted(Gamemodes.SKYWARS, "Railwork", true);
        config.save();

        ModConfig again = new ModConfig(file);
        again.init();
        RequeueSettings loaded = again.getRequeueSettings();
        assertTrue(loaded.isEnabled());
        assertTrue(loaded.isTaggedOnly());
        assertTrue(loaded.isMatchAll());
        assertFalse(loaded.isAutoTag(TagKind.SNIPER));
        assertNull(loaded.getMinimum(Gamemodes.BEDWARS, "FKDR"));
        assertEquals(7.0, loaded.getMinimum(Gamemodes.DUELS, "WS"));
        assertFalse(loaded.isPlayers());
        assertTrue(loaded.isMaps());
        assertTrue(loaded.isSlowGenerators());
        assertEquals(Collections.singletonList("Santa's Rush"), loaded.getMapBlacklist(Gamemodes.BEDWARS));
        assertEquals(Collections.singletonList("Railwork"), loaded.getMapBlacklist(Gamemodes.SKYWARS));
        assertTrue(again.getShoutSettings().isAutoTag(TagKind.SNIPER));
        assertEquals(3.0, again.getShoutSettings().getMinimum(Gamemodes.BEDWARS, "FKDR"));
    }

    @Test
    void theStatsThatMetTheRulesAreNamed() {
        RequeueSettings settings = new RequeueSettings();
        settings.setMinimum(Gamemodes.BEDWARS, "STAR", 500.0);
        Map<String, Double> values = new HashMap<>();
        values.put("FKDR", 12.0);
        values.put("STAR", 100.0);
        assertEquals(Collections.singleton("FKDR"), settings.dodgedStats(Gamemodes.BEDWARS, values));

        settings.setMatchAll(true);
        assertTrue(settings.dodgedStats(Gamemodes.BEDWARS, values).isEmpty(), "then it was for a tag or nick");
        settings.setMatchAll(false);
        settings.setTaggedOnly(true);
        assertTrue(settings.dodgedStats(Gamemodes.BEDWARS, values).isEmpty());

        settings.setAlwaysShowFlagged(false);
        assertTrue(settings.isFlagCounting());
        settings.setTaggedOnly(false);
        assertFalse(settings.isFlagCounting());
    }
}
