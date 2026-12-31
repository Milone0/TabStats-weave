package tabstats.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NameCompletionFieldTest {
    private static NameCompletionField field(String text) {
        NameCompletionField field = new NameCompletionField(null, 4, 100, 300, typed -> "HansPeter");
        field.setMaxStringLength(20);
        field.setText(text);
        return field;
    }

    @Test
    void findsTheNameAtTheEnd() {
        assertEquals(0, NameCompletionField.wordStart("ha"));
        assertEquals(3, NameCompletionField.wordStart("hi ha"));
        assertEquals(5, NameCompletionField.wordStart("/msg h"));
        assertEquals(-1, NameCompletionField.wordStart("hi h"));
        assertEquals(-1, NameCompletionField.wordStart("hi "));
        assertEquals(-1, NameCompletionField.wordStart(""));
        assertEquals(-1, NameCompletionField.wordStart("/msg"));
        assertEquals(-1, NameCompletionField.wordStart("hypixel.net"));
        assertEquals(-1, NameCompletionField.wordStart("f\u00FCrha"));
    }

    @Test
    void fillsInTheNameAsItIsWritten() {
        NameCompletionField field = field("hi hans");
        assertTrue(field.complete());
        assertEquals("hi HansPeter", field.getText());
        assertEquals(12, field.getCursorPosition());
    }

    @Test
    void onlyAtTheEndAndWhereItFits() {
        NameCompletionField field = field("hi hans");
        field.setCursorPosition(4);
        assertFalse(field.complete());
        assertFalse(field("hello there my hans").complete());
        assertFalse(field("hi ").complete());
    }
}
