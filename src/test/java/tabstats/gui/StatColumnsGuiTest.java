package tabstats.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.config.ModConfig;
import tabstats.config.StatColumnLayout;

import java.io.File;
import java.lang.reflect.Constructor;
import java.lang.reflect.Field;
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

    private Object configBefore;

    private static Field field(Class<?> owner, String name) throws ReflectiveOperationException {
        Field field = owner.getDeclaredField(name);
        field.setAccessible(true);
        return field;
    }

    /** The screen saves to the one config there is, which must not be that of the machine the test runs on. */
    @BeforeEach
    void useConfigOfItsOwn() throws ReflectiveOperationException {
        Constructor<ModConfig> constructor = ModConfig.class.getDeclaredConstructor(File.class);
        constructor.setAccessible(true);
        ModConfig config = constructor.newInstance(this.folder.resolve("config.json").toFile());
        config.init();
        this.configBefore = field(ModConfig.class, "instance").get(null);
        field(ModConfig.class, "instance").set(null, config);
    }

    @AfterEach
    void putConfigBack() throws ReflectiveOperationException {
        field(ModConfig.class, "instance").set(null, this.configBefore);
    }

    @SuppressWarnings("unchecked")
    private static List<GuiButton> buttons(GuiScreen screen) throws ReflectiveOperationException {
        return (List<GuiButton>) field(GuiScreen.class, "buttonList").get(screen);
    }

    /** The loop of GuiScreen.mouseClicked, which needs a running game for its sound. */
    private static List<Integer> click(StatColumnsGui screen, int x, int y) throws ReflectiveOperationException {
        List<Integer> pressed = new ArrayList<>();
        List<GuiButton> buttons = buttons(screen);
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
                GuiButton gamemode = buttons(screen).get(0);
                String label = gamemode.displayString;
                int y = gamemode.yPosition + (i < StatColumnLayout.GAMEMODES.length ? 1 : 19);

                assertEquals(Collections.singletonList(ID_GAMEMODE), click(screen, gamemode.xPosition + 50, y));
                assertTrue(!label.equals(buttons(screen).get(0).displayString), "shows the next gamemode");
            }
        }

        for (String gamemode : StatColumnLayout.GAMEMODES) {
            assertNull(ModConfig.getInstance().getStatColumns().getSortKey(gamemode));
        }
    }
}
