package tabstats.gui;

import net.minecraft.client.gui.GuiButton;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.config.ModConfig;
import tabstats.config.RequeueSettings;
import tabstats.config.TestConfig;
import tabstats.util.ChatColor;
import tabstats.util.GameMaps;
import tabstats.util.Gamemodes;

import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RequeueMapsGuiTest {
    private static final int ID_NEXT = 4;

    @TempDir
    Path folder;

    private TestConfig config;

    @BeforeEach
    void useConfigOfItsOwn() {
        this.config = new TestConfig(this.folder.resolve("config.json").toFile());
    }

    @AfterEach
    void putConfigBack() {
        this.config.close();
    }

    private static RequeueSettings settings() {
        return ModConfig.getInstance().getRequeueSettings();
    }

    private static GuiButton button(RequeueMapsGui screen, String label) throws ReflectiveOperationException {
        for (GuiButton button : Screens.buttons(screen)) {
            if (label.equals(ChatColor.stripColor(button.displayString))) {
                return button;
            }
        }
        throw new AssertionError("no button " + label);
    }

    private static void press(RequeueMapsGui screen, String label) throws ReflectiveOperationException {
        screen.actionPerformed(button(screen, label));
        screen.rebuildIfNeeded();
    }

    @Test
    void aMapIsFoundAndSwitched() throws ReflectiveOperationException {
        RequeueMapsGui screen = Screens.open(new RequeueMapsGui(null), 480, 270);
        screen.search("skyri");
        press(screen, "Sky Rise");
        assertEquals(Collections.singletonList("Sky Rise"), settings().getMapBlacklist(Gamemodes.BEDWARS));
        press(screen, "Sky Rise");
        assertTrue(settings().getMapBlacklist(Gamemodes.BEDWARS).isEmpty());
    }

    @Test
    void aMapNotOnTheListCanBeAdded() throws ReflectiveOperationException {
        RequeueMapsGui screen = Screens.open(new RequeueMapsGui(null), 480, 270);
        screen.search("Brand New");
        press(screen, "+ Brand New");
        assertTrue(settings().isMapBlacklisted(Gamemodes.BEDWARS, "Brand New"));
        assertEquals("Brand New", RequeueMapsGui.find("", Gamemodes.BEDWARS, null).get(0), "the blacklisted come first");
        assertEquals(GameMaps.of(Gamemodes.BEDWARS).names().size() + 1, RequeueMapsGui.find("", Gamemodes.BEDWARS, null).size());
    }

    @Test
    void theListCanBeNarrowedToAMode() throws ReflectiveOperationException {
        settings().setMapBlacklisted(Gamemodes.BEDWARS, "Brand New", true);
        settings().setMapBlacklisted(Gamemodes.BEDWARS, "Rise", true);
        RequeueMapsGui screen = Screens.open(new RequeueMapsGui(null), 480, 270);
        button(screen, "Brand New");
        press(screen, "Mode: All");
        button(screen, "Acropolis");
        assertThrows(AssertionError.class, () -> button(screen, "Rise"));
        press(screen, "Mode: Solo & Doubles");
        button(screen, "Rise");
        assertThrows(AssertionError.class, () -> button(screen, "Acropolis"));
        press(screen, "Mode: 3s & 4s");
        button(screen, "Mode: All");
    }

    @Test
    void skyWarsHasAListOfItsOwn() throws ReflectiveOperationException {
        RequeueMapsGui screen = Screens.open(new RequeueMapsGui(null), 480, 270);
        press(screen, "Mode: All");
        press(screen, "Game: Bed Wars");
        button(screen, "Mode: All");
        assertFalse(button(screen, "Slow gen: Bed Wars only").enabled);
        screen.search("steampunk");
        assertEquals("Steampunk", button(screen, "Steampunk").displayString, "not gold");
        press(screen, "Steampunk");
        assertTrue(settings().isMapBlacklisted(Gamemodes.SKYWARS, "Steampunk"));
        assertFalse(settings().isMapBlacklisted(Gamemodes.BEDWARS, "Steampunk"));
        press(screen, "Mode: All");
        press(screen, "Mode: Solo & Doubles");
        press(screen, "Mode: Mini");
        button(screen, "Mode: Mega");
        press(screen, "Game: SkyWars");
        button(screen, "Game: Bed Wars");
    }

    @Test
    void aMapOfAnotherModeIsNotOfferedAsNew() {
        assertTrue(RequeueMapsGui.find("Airshow", Gamemodes.BEDWARS, "3s & 4s").isEmpty());
        assertEquals(Collections.singletonList("Airshow"), RequeueMapsGui.find("airshow", Gamemodes.BEDWARS, "Solo & Doubles"));
    }

    @Test
    void slowMapsKeepTheirGoldenStarWhenBlacklisted() throws ReflectiveOperationException {
        RequeueMapsGui screen = Screens.open(new RequeueMapsGui(null), 480, 270);
        screen.search("airshow");
        assertEquals(ChatColor.GOLD + "* " + ChatColor.RESET + "Airshow", button(screen, "* Airshow").displayString);
        press(screen, "* Airshow");
        assertEquals(ChatColor.GOLD + "* " + ChatColor.RESET + ChatColor.RED + "Airshow", button(screen, "* Airshow").displayString);
        press(screen, "* Airshow");

        press(screen, "Slow gen: Allowed");
        assertEquals(ChatColor.GOLD + "* " + ChatColor.RESET + ChatColor.RED + "Airshow", button(screen, "* Airshow").displayString);
        assertFalse(button(screen, "* Airshow").enabled, "blacklisted with all slow ones");
        screen.search("sky rise");
        assertEquals("Sky Rise", button(screen, "Sky Rise").displayString);
        assertTrue(button(screen, "Sky Rise").enabled);
    }

    @Test
    void aNameTooLongForTheButtonIsCut() throws ReflectiveOperationException {
        RequeueMapsGui screen = Screens.open(new RequeueMapsGui(null), 480, 270);
        screen.search("A Very Long Name Of A Map");
        press(screen, "+ A Very Long N...");
        assertTrue(settings().isMapBlacklisted(Gamemodes.BEDWARS, "A Very Long Name Of A Map"));
        for (String game : new String[]{Gamemodes.BEDWARS, Gamemodes.SKYWARS}) {
            for (String name : GameMaps.of(game).names()) {
                assertTrue(name.length() <= 16, name);
            }
        }
    }

    @Test
    void everyPageFitsOnTheSmallestScreens() throws ReflectiveOperationException {
        for (int[] size : new int[][]{{320, 240}, {427, 240}, {480, 270}, {960, 540}}) {
            RequeueMapsGui screen = Screens.open(new RequeueMapsGui(null), size[0], size[1]);
            int maps = 0;
            while (true) {
                Screens.assertFits(screen);
                maps += (int) Screens.buttons(screen).stream().filter(button -> button.id >= 100).count();
                GuiButton next = Screens.buttons(screen).stream().filter(button -> button.id == ID_NEXT).findFirst().get();
                if (!next.enabled) {
                    break;
                }
                screen.actionPerformed(next);
                screen.rebuildIfNeeded();
            }
            assertEquals(GameMaps.of(Gamemodes.BEDWARS).names().size(), maps);
            Screens.assertFits(Screens.open(new AutoRequeueGui(null), size[0], size[1]));
        }
    }
}
