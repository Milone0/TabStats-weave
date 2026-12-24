package tabstats.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.config.ModConfig;
import tabstats.config.ShoutSettings;
import tabstats.config.TestConfig;
import tabstats.util.Gamemodes;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;

class ShoutSettingsGuiTest {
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

    private static ShoutSettingsGui open(int width, int height) {
        ShoutSettingsGui screen = new ShoutSettingsGui(null);
        screen.width = width;
        screen.height = height;
        screen.initGui();
        return screen;
    }

    @SuppressWarnings("unchecked")
    private static List<GuiTextField> fields(ShoutSettingsGui screen) throws ReflectiveOperationException {
        Field fields = ShoutSettingsGui.class.getDeclaredField("fields");
        fields.setAccessible(true);
        return (List<GuiTextField>) fields.get(screen);
    }

    @Test
    void whatWasTypedIsKeptWhenTheServerClosesTheScreen() throws ReflectiveOperationException {
        ShoutSettingsGui screen = open(960, 540);
        fields(screen).get(0).setText("345");

        screen.onGuiClosed();

        String stat = ShoutSettings.ruleStats(Gamemodes.BEDWARS)[0];
        assertEquals(345.0, ModConfig.getInstance().getShoutSettings().getMinimum(Gamemodes.BEDWARS, stat));
    }

    @Test
    void everythingFitsOnTheSmallestScreens() throws ReflectiveOperationException {
        for (int[] size : new int[][]{{320, 240}, {427, 240}, {480, 270}, {960, 540}}) {
            ShoutSettingsGui screen = open(size[0], size[1]);
            Screens.assertFits(screen);
            for (GuiTextField field : fields(screen)) {
                for (GuiButton button : Screens.buttons(screen)) {
                    boolean apart = field.yPosition + 18 <= button.yPosition || button.yPosition + 20 <= field.yPosition
                            || field.xPosition + 60 <= button.xPosition || button.xPosition + button.getButtonWidth() <= field.xPosition;
                    assertTrue(apart, button.displayString + " covers a field");
                }
            }
        }
    }
}
