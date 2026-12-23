package tabstats.gui;

import net.minecraft.client.gui.GuiTextField;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class TextFieldsTest {
    private static GuiTextField field(String text, int cursor) {
        GuiTextField field = new GuiTextField(0, null, 0, 0, 0, 18);
        field.setText(text);
        field.setCursorPosition(cursor);
        return field;
    }

    @Test
    void aDecimalCommaBecomesAPoint() {
        assertEquals("1.5", TextFields.numberIn("1,5"));
        assertEquals("15", TextFields.numberIn("a1 5x"));
    }

    @Test
    void aNumberIsLeftAloneWithItsCursorAndSelection() {
        GuiTextField field = field("12.5", 1);
        field.setSelectionPos(3);

        TextFields.keepNumber(field);

        assertEquals("12.5", field.getText());
        assertEquals(1, field.getCursorPosition());
        assertEquals(3, field.getSelectionEnd());
    }

    @Test
    void theCursorStaysInPlaceWhenALetterIsDropped() {
        GuiTextField field = field("1x25", 2);

        TextFields.keepNumber(field);

        assertEquals("125", field.getText());
        assertEquals(1, field.getCursorPosition());
    }

    @Test
    void aRebuiltFieldKeepsWhatWasTyped() {
        GuiTextField old = field("some-key", 2);
        old.setSelectionPos(5);
        old.setFocused(true);
        GuiTextField rebuilt = field("", 0);

        TextFields.carryOver(old, rebuilt);

        assertEquals("some-key", rebuilt.getText());
        assertEquals(2, rebuilt.getCursorPosition());
        assertEquals(5, rebuilt.getSelectionEnd());
        assertTrue(rebuilt.isFocused());
    }
}
