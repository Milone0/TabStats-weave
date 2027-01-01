package tabstats.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiTextField;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import tabstats.config.ModConfig;
import tabstats.config.ShoutSettings;
import tabstats.config.StatsSource;
import tabstats.config.TestConfig;
import tabstats.util.Gamemodes;

import java.lang.reflect.Field;
import java.nio.file.Path;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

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

    @SuppressWarnings("unchecked")
    private static List<GuiTextField> fields(RulesGui screen) throws ReflectiveOperationException {
        Field fields = RulesGui.class.getDeclaredField("fields");
        fields.setAccessible(true);
        return (List<GuiTextField>) fields.get(screen);
    }

    @Test
    void whatWasTypedIsKeptWhenTheServerClosesTheScreen() throws ReflectiveOperationException {
        ShoutSettingsGui screen = Screens.open(new ShoutSettingsGui(null), 960, 540);
        fields(screen).get(0).setText("345");

        screen.onGuiClosed();

        String stat = ShoutSettings.ruleStats(Gamemodes.BEDWARS)[0];
        assertEquals(345.0, ModConfig.getInstance().getShoutSettings().getMinimum(Gamemodes.BEDWARS, stat));
    }

    private static ShoutSettings settings() {
        return ModConfig.getInstance().getShoutSettings();
    }

    @Test
    void whatWasNotTypedStaysAsItIsInUse() throws ReflectiveOperationException {
        String[] stats = ShoutSettings.ruleStats(Gamemodes.BEDWARS);
        settings().setMinimum(Gamemodes.BEDWARS, stats[0], 123456789.0);
        ShoutSettingsGui screen = Screens.open(new ShoutSettingsGui(null), 960, 540);
        // Such as by a config that could be read only now
        settings().setMinimum(Gamemodes.BEDWARS, stats[1], 7.5);
        settings().setMinimum(Gamemodes.BEDWARS, stats[2], null);
        fields(screen).get(3).setText("42");
        Screens.open(screen, 427, 240);

        screen.onGuiClosed();

        assertEquals(123456789.0, settings().getMinimum(Gamemodes.BEDWARS, stats[0]), "too long for the field");
        assertEquals(7.5, settings().getMinimum(Gamemodes.BEDWARS, stats[1]));
        assertNull(settings().getMinimum(Gamemodes.BEDWARS, stats[2]));
        assertEquals(42.0, settings().getMinimum(Gamemodes.BEDWARS, stats[3]), "typed before the window changed its size");
    }

    @Test
    void aMinimumCanBeTakenBackAfterItWasStored() throws ReflectiveOperationException {
        String stat = ShoutSettings.ruleStats(Gamemodes.BEDWARS)[0];
        settings().setMinimum(Gamemodes.BEDWARS, stat, 3.0);
        ShoutSettingsGui screen = Screens.open(new ShoutSettingsGui(null), 960, 540);
        for (String typed : new String[]{"5", "3", "", "3"}) {
            fields(screen).get(0).setText(typed);
            // As when a screen on top of it is opened, and this one comes back after it
            screen.onGuiClosed();
            Screens.open(screen, 960, 540);
            assertEquals(typed.isEmpty() ? null : Double.valueOf(typed), settings().getMinimum(Gamemodes.BEDWARS, stat));
        }
    }

    @Test
    void aSmallMinimumIsShownAsItWasTyped() throws ReflectiveOperationException {
        String[] stats = ShoutSettings.ruleStats(Gamemodes.BEDWARS);
        settings().setMinimum(Gamemodes.BEDWARS, stats[0], 0.0005);
        settings().setMinimum(Gamemodes.BEDWARS, stats[1], 2.5);
        ShoutSettingsGui screen = Screens.open(new ShoutSettingsGui(null), 960, 540);
        assertEquals("0.0005", fields(screen).get(0).getText());
        assertEquals("2.5", fields(screen).get(1).getText());
    }

    @Test
    void onlyWhatBordicLacksIsExplained() throws ReflectiveOperationException {
        String[] stats = ShoutSettings.ruleStats(Gamemodes.BEDWARS);
        ShoutSettingsGui screen = Screens.open(new ShoutSettingsGui(null), 960, 540);
        for (StatsSource source : StatsSource.values()) {
            settings().setLacking(source::lacks);
            for (int i = 0; i < stats.length; i++) {
                GuiTextField field = fields(screen).get(i);
                String expected = source.lacks(stats[i]) ? stats[i] : null;
                assertEquals(expected, screen.lackingAt(field.xPosition + 5, field.yPosition + 5), stats[i]);
                assertEquals(expected, screen.lackingAt(field.xPosition - 40, field.yPosition + 5), "the name beside it");
                assertNull(screen.lackingAt(field.xPosition + 5, field.yPosition - 2));
            }
        }
    }

    @Test
    void everythingFitsOnTheSmallestScreens() throws ReflectiveOperationException {
        for (int[] size : new int[][]{{320, 240}, {427, 240}, {480, 270}, {960, 540}}) {
            for (RulesGui screen : new RulesGui[]{new ShoutSettingsGui(null), new RequeuePlayersGui(null)}) {
                Screens.open(screen, size[0], size[1]);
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
}
