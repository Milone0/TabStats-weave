package tabstats.gui;

import net.minecraft.client.gui.GuiButton;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.config.ModConfig;
import tabstats.config.StatColumnLayout;
import tabstats.config.TestConfig;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatColumnsGuiTest {
    private static final int ID_GAMEMODE = 1;

    @TempDir
    Path folder;

    private TestConfig config;

    /** The screen saves to the one config there is, which must not be that of the machine the test runs on. */
    @BeforeEach
    void useConfigOfItsOwn() {
        this.config = new TestConfig(this.folder.resolve("config.json").toFile());
    }

    @AfterEach
    void putConfigBack() {
        this.config.close();
    }

    /** The loop of GuiScreen.mouseClicked, which needs a running game for its sound. */
    private static List<Integer> click(StatColumnsGui screen, int x, int y) throws ReflectiveOperationException {
        List<Integer> pressed = new ArrayList<>();
        List<GuiButton> buttons = Screens.buttons(screen);
        for (int i = 0; i < buttons.size(); i++) {
            GuiButton button = buttons.get(i);
            if (button.mousePressed(null, x, y)) {
                pressed.add(button.id);
                screen.actionPerformed(button);
            }
        }
        screen.rebuildIfNeeded();
        return pressed;
    }

    @Test
    void oneClickOnTheGamemodePressesNothingElse() throws ReflectiveOperationException {
        for (int[] size : new int[][]{{960, 540}, {640, 360}, {480, 270}, {427, 240}}) {
            StatColumnsGui screen = new StatColumnsGui(null);
            screen.width = size[0];
            screen.height = size[1];
            screen.initGui();
            // Twice around the gamemodes, at the top and the bottom edge of the button
            for (int i = 0; i < 2 * StatColumnLayout.GAMEMODES.length; i++) {
                GuiButton gamemode = Screens.buttons(screen).get(0);
                String label = gamemode.displayString;
                int y = gamemode.yPosition + (i < StatColumnLayout.GAMEMODES.length ? 1 : 19);

                assertEquals(Collections.singletonList(ID_GAMEMODE), click(screen, gamemode.xPosition + 50, y));
                assertTrue(!label.equals(Screens.buttons(screen).get(0).displayString), "shows the next gamemode");
            }
        }

        for (String gamemode : StatColumnLayout.GAMEMODES) {
            assertNull(ModConfig.getInstance().getStatColumns().getSortKey(gamemode));
        }
    }

    @Test
    void everythingFitsOnTheSmallestScreensInEveryGamemode() throws ReflectiveOperationException {
        for (int[] size : new int[][]{{320, 240}, {427, 240}, {480, 270}, {960, 540}}) {
            StatColumnsGui screen = new StatColumnsGui(null);
            screen.width = size[0];
            screen.height = size[1];
            screen.initGui();
            for (int i = 0; i < StatColumnLayout.GAMEMODES.length; i++) {
                Screens.assertFits(screen);
                GuiButton gamemode = Screens.buttons(screen).get(0);
                click(screen, gamemode.xPosition + 5, gamemode.yPosition + 5);
            }
        }
    }
}
