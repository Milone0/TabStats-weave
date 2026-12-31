package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiTextField;
import tabstats.util.Reflect;

import java.lang.reflect.Field;
import java.util.function.Function;

/**
 * The line the player types their chat into, with the rest of a name shown in gray behind the cursor.
 * It takes the place of the one {@link GuiChat} makes, as there is no event for drawing on top of a screen.
 */
public final class NameCompletionField extends GuiTextField {
    private static final Field INPUT = Reflect.field(GuiChat.class, "inputField", "field_146415_a");
    private static final Field LINE_SCROLL = Reflect.field(GuiTextField.class, "lineScrollOffset", "field_146225_q");
    private static final int HEIGHT = 12;
    private static final int GRAY = 0x808080;
    /** Ordinary words would have a name behind them from their first letter on. */
    private static final int MIN_TYPED = 2;

    private final FontRenderer font;
    /** Finds the name for the last word of a text, or null. */
    private final Function<String, String> names;

    NameCompletionField(FontRenderer font, int x, int y, int width, Function<String, String> names) {
        super(0, font, x, y, width, HEIGHT);
        this.font = font;
        this.names = names;
    }

    /**
     * Puts such a field into a chat that does not have one yet. Call every tick: Minecraft makes a new
     * field when the window changes its size. Leaves a field of another mod alone.
     *
     * @param names is given the text and its last word starts at {@link #wordStart}
     */
    public static void installIn(GuiChat chat, Function<String, String> names) {
        GuiTextField old = Reflect.get(INPUT, chat);
        if (old == null || old.getClass() != GuiTextField.class) {
            return;
        }

        NameCompletionField field = new NameCompletionField(Minecraft.getMinecraft().fontRendererObj,
                old.xPosition, old.yPosition, old.getWidth(), names);
        field.setEnableBackgroundDrawing(old.getEnableBackgroundDrawing());
        field.setMaxStringLength(old.getMaxStringLength());
        TextFields.carryOver(old, field);
        field.setCanLoseFocus(false);
        Reflect.set(INPUT, chat, field);
    }

    /** The field of a chat, or null when it has another one. */
    public static NameCompletionField of(GuiChat chat) {
        Object field = Reflect.get(INPUT, chat);
        return field instanceof NameCompletionField ? (NameCompletionField) field : null;
    }

    /**
     * Where the name at the end of a text starts, or -1 when there is none long enough. After a command
     * one letter is enough, as a name is likely there.
     */
    public static int wordStart(String text) {
        int start = text.length();
        while (start > 0 && isNamePart(text.charAt(start - 1))) {
            start--;
        }
        int typed = text.length() - start;
        if (typed < (text.startsWith("/") ? 1 : MIN_TYPED)) {
            return -1;
        }
        // Not the command itself, nor a part of a link or of a word with an umlaut
        return start == 0 || " (@".indexOf(text.charAt(start - 1)) >= 0 ? start : -1;
    }

    private static boolean isNamePart(char c) {
        return c >= 'a' && c <= 'z' || c >= 'A' && c <= 'Z' || c >= '0' && c <= '9' || c == '_';
    }

    /** The name offered right now, or null. Only at the end of the text, as it would cover the rest. */
    private String offered() {
        String text = getText();
        if (getCursorPosition() != text.length() || getSelectionEnd() != text.length()) {
            return null;
        }
        int start = wordStart(text);
        String name = start < 0 ? null : this.names.apply(text);
        return name != null && start + name.length() <= getMaxStringLength() ? name : null;
    }

    /** Fills in the name that is shown, written the way the player writes it. False when none is. */
    public boolean complete() {
        String name = offered();
        if (name == null) {
            return false;
        }
        String text = getText();
        setText(text.substring(0, wordStart(text)) + name);
        return true;
    }

    @Override
    public void drawTextBox() {
        super.drawTextBox();
        String name = getVisible() ? offered() : null;
        Integer scroll = Reflect.get(LINE_SCROLL, this);
        if (name == null || scroll == null) {
            return;
        }

        String text = getText();
        int typedWidth = this.font.getStringWidth(text.substring(Math.min(scroll, text.length())));
        String rest = this.font.trimStringToWidth(name.substring(text.length() - wordStart(text)), getWidth() - typedWidth);
        boolean box = getEnableBackgroundDrawing();
        this.font.drawStringWithShadow(rest, this.xPosition + (box ? 4 : 0) + typedWidth,
                this.yPosition + (box ? (HEIGHT - 8) / 2 : 0), GRAY);
    }
}
