package tabstats.gui;

import net.minecraft.client.gui.GuiButton;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.config.TestConfig;

import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;

class AutoRequeueGuiTest {
    private static final int ID_AUTO = 1;
    private static final int ID_PLAYERS_TOGGLE = 3;
    private static final int ID_MAPS_TOGGLE = 5;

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

    private static GuiButton button(AutoRequeueGui screen, int id) throws ReflectiveOperationException {
        for (GuiButton button : Screens.buttons(screen)) {
            if (button.id == id) {
                return button;
            }
        }
        throw new AssertionError("no button " + id);
    }

    private static void assertShown(AutoRequeueGui screen, boolean all, boolean players, boolean maps) throws ReflectiveOperationException {
        assertEquals("Auto Requeue: " + Labels.enabled(all), button(screen, ID_AUTO).displayString);
        assertEquals(Labels.onOff(players), button(screen, ID_PLAYERS_TOGGLE).displayString);
        assertEquals(Labels.onOff(maps), button(screen, ID_MAPS_TOGGLE).displayString);
    }

    @Test
    void everyButtonShowsWhatAnotherSwitched() throws ReflectiveOperationException {
        AutoRequeueGui screen = Screens.open(new AutoRequeueGui(null), 480, 270);
        assertShown(screen, false, false, false);
        screen.actionPerformed(button(screen, ID_AUTO));
        assertShown(screen, true, true, true);
        screen.actionPerformed(button(screen, ID_MAPS_TOGGLE));
        screen.actionPerformed(button(screen, ID_AUTO));
        assertShown(screen, false, false, false);
        screen.actionPerformed(button(screen, ID_AUTO));
        assertShown(screen, true, true, false);
        screen.actionPerformed(button(screen, ID_PLAYERS_TOGGLE));
        assertShown(screen, false, false, false);
    }
}
