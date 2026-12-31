package tabstats.gui;

import net.minecraft.client.gui.GuiChat;
import org.junit.jupiter.api.Test;
import tabstats.util.Reflect;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class NameCompletionFieldTest {
    private final GuiChat chat = new GuiChat();
    private List<String> names = Arrays.asList("HansPeter", "Hans_2");
    private long tab = NameCompletionField.NO_TAB;
    private long presses;

    private NameCompletionField field(String text) {
        NameCompletionField field = new NameCompletionField(null, 4, 100, 300, typed -> this.names, () -> this.tab);
        field.setMaxStringLength(20);
        field.setFocused(true);
        field.setText(text);
        Reflect.set(Reflect.field(GuiChat.class, "inputField"), this.chat, field);
        NameCompletionField.keepOthersOut(this.chat);
        return field;
    }

    /** As the chat does it on Lunar, which has names of its own and answers right away. */
    private void pressTab(NameCompletionField field, String... lunar) {
        this.tab = ++this.presses;
        field.getCursorPosition();
        Reflect.set(Reflect.field(GuiChat.class, "waitingOnAutocomplete"), this.chat, true);
        this.chat.onAutocompleteResponse(lunar);
        Reflect.set(Reflect.field(GuiChat.class, "waitingOnAutocomplete"), this.chat, false);
        field.textboxKeyTyped('\t', 15);
        this.tab = NameCompletionField.NO_TAB;
    }

    @Test
    void findsTheNameAtTheEnd() {
        assertEquals(0, NameCompletionField.wordStart("ha"));
        assertEquals(3, NameCompletionField.wordStart("hi ha"));
        assertEquals(5, NameCompletionField.wordStart("/msg h"));
        assertEquals(5, NameCompletionField.wordStart("/msg "));
        assertEquals(10, NameCompletionField.wordStart("/p accept "));
        assertEquals(-1, NameCompletionField.wordStart("/p "));
        assertEquals(4, NameCompletionField.wordStart("/bw "));
        assertEquals(9, NameCompletionField.wordStart("/bw Hans "));
        assertEquals(-1, NameCompletionField.wordStart("/msg Hans "));
        assertEquals(-1, NameCompletionField.wordStart("hi h"));
        assertEquals(-1, NameCompletionField.wordStart("hi "));
        assertEquals(-1, NameCompletionField.wordStart(""));
        assertEquals(-1, NameCompletionField.wordStart("/msg"));
        assertEquals(-1, NameCompletionField.wordStart("hypixel.net"));
        assertEquals(-1, NameCompletionField.wordStart("f\u00FCrha"));
    }

    @Test
    void tabGoesThroughTheNamesForWhatWasTyped() {
        NameCompletionField field = field("hi hans");
        pressTab(field);
        assertEquals("hi HansPeter", field.getText());
        assertEquals(12, field.getCursorPosition());
        pressTab(field);
        assertEquals("hi Hans_2", field.getText());
        pressTab(field);
        assertEquals("hi HansPeter", field.getText(), "from the start again");
    }

    @Test
    void holdingTabStaysAtTheName() {
        NameCompletionField field = field("ha");
        pressTab(field);
        this.tab = NameCompletionField.HELD_TAB;
        field.getCursorPosition();
        field.writeText("Lunar");
        assertEquals("HansPeter", field.getText());
    }

    @Test
    void whatTheChatFoundBeforeIsDropped() {
        Reflect.set(Reflect.field(GuiChat.class, "playerNamesFound"), this.chat, true);
        field("ha");
        assertEquals(false, Reflect.get(Reflect.field(GuiChat.class, "playerNamesFound"), this.chat));
    }

    @Test
    void typingStartsOver() {
        NameCompletionField field = field("ha");
        pressTab(field);
        field.textboxKeyTyped(' ', 0);
        field.textboxKeyTyped('h', 0);
        field.textboxKeyTyped('a', 0);
        this.names = Arrays.asList("Hanna");
        pressTab(field);
        assertEquals("HansPeter Hanna", field.getText());
    }

    @Test
    void goesThroughAllNamesBeforeTheFirstLetter() {
        NameCompletionField field = field("/msg ");
        pressTab(field);
        pressTab(field);
        assertEquals("/msg Hans_2", field.getText());
    }

    @Test
    void lunarNeverPutsInOrListsAName() {
        NameCompletionField field = field("hi hans");
        // Several that share what is typed would be listed in the chat, which there is none of here
        pressTab(field, "Hans_a", "Hans_b");
        assertEquals("hi HansPeter", field.getText());
        pressTab(field, "HansPeter", "HansPeter2");
        assertEquals("hi Hans_2", field.getText());

        this.names = Collections.emptyList();
        field = field("hi mi");
        pressTab(field, "Milone0", "Mixer");
        pressTab(field, "Milone0");
        assertEquals("hi mi", field.getText());
    }

    @Test
    void onlyAtTheEndAndWhereItFits() {
        NameCompletionField field = field("hi hans");
        field.setCursorPosition(4);
        pressTab(field);
        assertEquals("hi hans", field.getText());

        field = field("hello there my hans");
        pressTab(field);
        assertEquals("hello there my hans", field.getText());
    }

    @Test
    void aNameClickedInTheChatIsPutInAfterIt() {
        NameCompletionField field = field("hi hans");
        pressTab(field);
        field.writeText(" Hugo");
        assertEquals("hi HansPeter Hugo", field.getText());
    }
}
