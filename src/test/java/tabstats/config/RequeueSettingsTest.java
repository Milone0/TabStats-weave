package tabstats.config;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.util.Gamemodes;

import java.io.File;
import java.nio.file.Path;
import java.util.Collections;
import java.util.EnumSet;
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
        assertTrue(again.getShoutSettings().isAutoTag(TagKind.SNIPER));
        assertEquals(3.0, again.getShoutSettings().getMinimum(Gamemodes.BEDWARS, "FKDR"));
    }
}
