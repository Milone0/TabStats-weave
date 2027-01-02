package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.FontRenderer;
import net.minecraft.client.gui.GuiChat;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import tabstats.recorder.Recorder;
import tabstats.util.Reflect;

import java.lang.reflect.Field;
import java.util.AbstractList;
import java.util.ArrayList;
import java.util.List;
import java.util.function.LongSupplier;
import java.util.function.Function;
import java.util.regex.Pattern;

/**
 * The line the player types their chat into, with the rest of a name shown in gray behind the cursor.
 * It takes the place of the one {@link GuiChat} makes, as there is no event for drawing on top of a screen.
 *
 * <p>There is none for a key pressed in a screen either. But on Tab, {@code GuiChat.autocompletePlayerNames}
 * asks for the cursor before anything else, so that is when the name is filled in. The completion of the game,
 * and the one of Lunar that comes before it, are kept out altogether: while Tab is dealt with nothing else
 * changes the text, and the chat cannot keep the names they find, which it would list.
 */
public final class NameCompletionField extends GuiTextField {
    private static final Field INPUT = Reflect.field(GuiChat.class, "inputField", "field_146415_a");
    private static final Field LINE_SCROLL = Reflect.field(GuiTextField.class, "lineScrollOffset", "field_146225_q");
    private static final Field WAITING = Reflect.field(GuiChat.class, "waitingOnAutocomplete");
    private static final Field FOUND = Reflect.field(GuiChat.class, "playerNamesFound");
    private static final Field FOUND_NAMES = Reflect.field(GuiChat.class, "foundPlayerNames");
    /** Returned instead of the time of a Tab when the key at hand is another one. */
    static final long NO_TAB = Long.MIN_VALUE;
    /** The same for a Tab that is only held: it goes to no other name, as that would go past the one shown. */
    static final long HELD_TAB = NO_TAB + 1;
    private static final int HEIGHT = 12;
    private static final int GRAY = 0x808080;
    /** Ordinary words would have a name behind them from their first letter on. */
    private static final int MIN_TYPED = 2;
    /** Commands with only a player next, or with words of the mod's own: something is offered before the first letter. */
    private static final Pattern KNOWN_NEXT = Pattern.compile("(?i)^/(?:msg|message|w|whisper|tell"
            + "|(?:p|party) (?:invite|accept|kick|transfer|promote|demote)|(?:bw|sw|duels)(?: .*)?) $");

    private final FontRenderer font;
    /** Finds the names for the last word of a text, the likeliest first. */
    private final Function<String, List<String>> names;
    /** When the Tab at hand was pressed, or {@link #NO_TAB} or {@link #HELD_TAB}. */
    private final LongSupplier tab;
    private long handledTab = NO_TAB;
    /** What the player typed themselves in front of the name that Tab filled in, and the names Tab goes through. */
    private String before;
    private List<String> found;
    /** Which of {@link #found} is filled in, or -1 when the text is only what the player typed. */
    private int shown = -1;

    NameCompletionField(FontRenderer font, int x, int y, int width, Function<String, List<String>> names, LongSupplier tab) {
        super(0, font, x, y, width, HEIGHT);
        this.font = font;
        this.names = names;
        this.tab = tab;
    }

    /**
     * Puts such a field into a chat that does not have one yet. Call every tick: Minecraft makes a new
     * field when the window changes its size. Leaves a field of another mod alone.
     *
     * @param names is given the text, whose last word starts at {@link #wordStart}
     */
    public static void installIn(GuiChat chat, Function<String, List<String>> names) {
        GuiTextField old = Reflect.get(INPUT, chat);
        if (old == null || old.getClass() != GuiTextField.class) {
            return;
        }

        NameCompletionField field = new NameCompletionField(Minecraft.getMinecraft().fontRendererObj,
                old.xPosition, old.yPosition, old.getWidth(), names,
                NameCompletionField::tabAtHand);
        field.setEnableBackgroundDrawing(old.getEnableBackgroundDrawing());
        field.setMaxStringLength(old.getMaxStringLength());
        TextFields.carryOver(old, field);
        field.setCanLoseFocus(false);
        Reflect.set(INPUT, chat, field);
        keepOthersOut(chat);
    }

    private static long tabAtHand() {
        if (!Keyboard.getEventKeyState() || Keyboard.getEventKey() != Keyboard.KEY_TAB) {
            return NO_TAB;
        }
        return Keyboard.isRepeatEvent() ? HELD_TAB : Keyboard.getEventNanoseconds();
    }

    /** Takes from a chat what it has found or waits for, and has it forget whatever it finds from now on. */
    static void keepOthersOut(GuiChat chat) {
        Reflect.set(WAITING, chat, false);
        Reflect.set(FOUND, chat, false);
        Reflect.set(FOUND_NAMES, chat, new AbstractList<String>() {
            @Override
            public boolean add(String name) {
                return false;
            }

            @Override
            public String get(int index) {
                throw new IndexOutOfBoundsException();
            }

            @Override
            public int size() {
                return 0;
            }
        });
    }

    /** The field of a chat, or null when it has another one. */
    public static NameCompletionField of(GuiChat chat) {
        Object field = Reflect.get(INPUT, chat);
        return field instanceof NameCompletionField ? (NameCompletionField) field : null;
    }

    /**
     * Where the name at the end of a text starts, or -1 when there is none long enough. After a command
     * one letter is enough, as a name is likely there, and none where it is known what can follow.
     */
    public static int wordStart(String text) {
        if (KNOWN_NEXT.matcher(text).matches()) {
            return text.length();
        }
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

    /** The names for what the player typed, the likeliest first. Only at the end of the text, as they would cover the rest. */
    private List<String> offered() {
        List<String> fitting = new ArrayList<>();
        String text = getText();
        int start = wordStart(text);
        if (start < 0 || super.getCursorPosition() != text.length() || getSelectionEnd() != text.length()) {
            return fitting;
        }
        for (String name : this.names.apply(text)) {
            if (start + name.length() <= getMaxStringLength()) {
                fitting.add(name);
            }
        }
        return fitting;
    }

    /** Fills in the name that is shown, or puts the next one that fits in place of the one filled in last. */
    private void complete() {
        if (this.shown < 0) {
            this.found = offered();
            this.before = getText().substring(0, Math.max(0, wordStart(getText())));
        } else if (super.getCursorPosition() != getText().length()) {
            return;
        }
        Recorder.write("complete", "typed", getText(), "found", this.found, "was", this.shown);
        if (!this.found.isEmpty()) {
            this.shown = (this.shown + 1) % this.found.size();
            super.setText(this.before + this.found.get(this.shown));
        }
    }

    @Override
    public int getCursorPosition() {
        // The constructor of the game's field may ask as well. It is asked several times for each Tab
        long pressed = this.tab == null ? NO_TAB : this.tab.getAsLong();
        if (pressed != NO_TAB && pressed != HELD_TAB && pressed != this.handledTab) {
            this.handledTab = pressed;
            complete();
        }
        return super.getCursorPosition();
    }

    @Override
    public void setText(String text) {
        this.shown = -1;
        super.setText(text);
    }

    @Override
    public void writeText(String text) {
        if (this.tab.getAsLong() == NO_TAB) {
            this.shown = -1;
            super.writeText(text);
        }
    }

    @Override
    public void deleteFromCursor(int count) {
        if (this.tab.getAsLong() == NO_TAB) {
            this.shown = -1;
            super.deleteFromCursor(count);
        }
    }

    @Override
    public void drawTextBox() {
        super.drawTextBox();
        Integer scroll = Reflect.get(LINE_SCROLL, this);
        List<String> offered = getVisible() && this.shown < 0 ? offered() : new ArrayList<>();
        if (offered.isEmpty() || scroll == null) {
            return;
        }
        String name = offered.get(0);

        String text = getText();
        int typedWidth = this.font.getStringWidth(text.substring(Math.min(scroll, text.length())));
        String rest = this.font.trimStringToWidth(name.substring(text.length() - wordStart(text)), getWidth() - typedWidth);
        boolean box = getEnableBackgroundDrawing();
        this.font.drawStringWithShadow(rest, this.xPosition + (box ? 4 : 0) + typedWidth,
                this.yPosition + (box ? (HEIGHT - 8) / 2 : 0), GRAY);
    }
}
