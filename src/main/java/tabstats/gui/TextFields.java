package tabstats.gui;

import net.minecraft.client.gui.GuiTextField;

/** What the screens with text fields have in common. */
final class TextFields {
    private TextFields() {
    }

    /**
     * Takes over what was typed so far, cursor and selection included. Minecraft builds a screen
     * anew when the window changes its size, and the fields with it.
     */
    static void carryOver(GuiTextField from, GuiTextField to) {
        to.setText(from.getText());
        to.setFocused(from.isFocused());
        to.setCursorPosition(from.getCursorPosition());
        to.setSelectionPos(from.getSelectionEnd());
    }

    /**
     * Drops what is no part of a number, typed or pasted. The cursor stays where it is, and the
     * field is not touched when there is nothing to drop: setting the text moves the cursor to the
     * end and ends the selection.
     */
    static void keepNumber(GuiTextField field) {
        String text = field.getText();
        String number = numberIn(text);
        if (!number.equals(text)) {
            int cursor = numberIn(text.substring(0, field.getCursorPosition())).length();
            field.setText(number);
            field.setCursorPosition(cursor);
        }
    }

    /** The digits and points of a text; a decimal comma counts as a point. */
    static String numberIn(String text) {
        return text.replace(',', '.').replaceAll("[^0-9.]", "");
    }
}
