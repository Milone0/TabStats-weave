package tabstats.gui;

import net.minecraft.client.gui.GuiButton;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.config.ModConfig;
import tabstats.config.RequeueSettings;
import tabstats.config.TestConfig;
import tabstats.util.BedwarsMaps;
import tabstats.util.ChatColor;

import java.nio.file.Path;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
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
        assertEquals(Collections.singletonList("Sky Rise"), settings().getMapBlacklist());
        press(screen, "Sky Rise");
        assertTrue(settings().getMapBlacklist().isEmpty());
    }

    @Test
    void aMapNotOnTheListCanBeAdded() throws ReflectiveOperationException {
        RequeueMapsGui screen = Screens.open(new RequeueMapsGui(null), 480, 270);
        screen.search("Brand New");
        press(screen, "+ Brand New");
        assertTrue(settings().isMapBlacklisted("Brand New"));
        assertEquals("Brand New", RequeueMapsGui.find("").get(0), "the blacklisted come first");
        assertEquals(BedwarsMaps.names().size() + 1, RequeueMapsGui.find("").size());
    }

    @Test
    void slowMapsAreGoldEvenWhileAllowed() throws ReflectiveOperationException {
        RequeueMapsGui screen = Screens.open(new RequeueMapsGui(null), 480, 270);
        screen.search("airshow");
        assertEquals(ChatColor.GOLD + "Airshow", button(screen, "Airshow").displayString);
        press(screen, "Airshow");
        assertEquals(ChatColor.RED + "Airshow", button(screen, "Airshow").displayString);
    }

    @Test
    void aNameTooLongForTheButtonIsCut() throws ReflectiveOperationException {
        RequeueMapsGui screen = Screens.open(new RequeueMapsGui(null), 480, 270);
        screen.search("A Very Long Name Of A Map");
        press(screen, "+ A Very Long N...");
        assertTrue(settings().isMapBlacklisted("A Very Long Name Of A Map"));
        for (String name : BedwarsMaps.names()) {
            assertTrue(name.length() <= 16, name);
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
            assertEquals(BedwarsMaps.names().size(), maps);
            Screens.assertFits(Screens.open(new AutoRequeueGui(null), size[0], size[1]));
        }
    }
}
