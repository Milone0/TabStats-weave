package tabstats.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApiKeyGuiTest {
    /** As wide as the field gets with the usual font. */
    private static final int FIELD_WIDTH = 226;

    @Test
    void theShowButtonIsOnTheScreenHoweverNarrow() {
        for (int width = 320; width <= 960; width++) {
            int x = AbstractApiKeyGui.fieldX(width, FIELD_WIDTH);
            assertTrue(x >= 0 && x + FIELD_WIDTH + 10 + 60 <= width, "at " + width);
        }
        assertEquals(960 / 2 - FIELD_WIDTH / 2, AbstractApiKeyGui.fieldX(960, FIELD_WIDTH), "centred where there is room");
    }
}
