package tabstats.gui;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;

class SourceListNotesTest {
    @Test
    void aNoteStaysUntilTheSourceIsSeenTo() {
        SourceListGui.noteRejected("Urchin");
        assertNotNull(SourceListGui.note("Urchin"));
        assertNull(SourceListGui.note("Xadia"));
        SourceListGui.clearNote("Urchin");
        assertNull(SourceListGui.note("Urchin"));
    }
}
