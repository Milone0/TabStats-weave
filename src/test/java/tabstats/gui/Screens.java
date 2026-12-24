package tabstats.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

import java.lang.reflect.Field;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertTrue;

/** What the tests of the screens share. */
final class Screens {
    private Screens() {
    }

    static <T extends GuiScreen> T open(T screen, int width, int height) {
        screen.width = width;
        screen.height = height;
        screen.initGui();
        return screen;
    }

    @SuppressWarnings("unchecked")
    static List<GuiButton> buttons(GuiScreen screen) throws ReflectiveOperationException {
        Field buttons = GuiScreen.class.getDeclaredField("buttonList");
        buttons.setAccessible(true);
        return (List<GuiButton>) buttons.get(screen);
    }

    /** Every button is on the screen in full, and none covers another. */
    static void assertFits(GuiScreen screen) throws ReflectiveOperationException {
        List<GuiButton> buttons = buttons(screen);
        String size = " at " + screen.width + "x" + screen.height;
        for (GuiButton button : buttons) {
            assertTrue(button.xPosition >= 0 && button.xPosition + button.getButtonWidth() <= screen.width
                    && button.yPosition >= 0 && button.yPosition + 20 <= screen.height, button.displayString + size);
            for (GuiButton other : buttons) {
                assertTrue(button == other || button.yPosition + 20 <= other.yPosition || other.yPosition + 20 <= button.yPosition
                        || button.xPosition + button.getButtonWidth() <= other.xPosition || other.xPosition + other.getButtonWidth() <= button.xPosition,
                        button.displayString + " covers " + other.displayString + size);
            }
        }
    }
}
