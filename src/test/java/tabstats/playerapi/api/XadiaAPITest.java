package tabstats.playerapi.api;

import org.junit.jupiter.api.Test;
import tabstats.playerapi.exception.BadJsonException;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class XadiaAPITest {
    private static final String ANSWER = "{\"results\":["
            + "{\"query\":\"AAAAAAAA-AAAA-AAAA-AAAA-AAAAAAAAAAAA\",\"found\":true,\"tags\":["
            + "{\"type\":\"sniper\",\"label\":\"Sniper\",\"reason\":\"queue dodging\",\"verified\":true},"
            + "{\"type\":\"Alt\",\"label\":\"Alt\",\"reason\":null,\"verified\":null}]},"
            + "{\"query\":\"bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb\",\"found\":false,\"tags\":[]},"
            + "{\"found\":true,\"tags\":[]}"
            + "]}";

    @Test
    void readsTagsPerPlayerByCompactUuid() throws Exception {
        Map<String, List<XadiaAPI.XadiaTag>> parsed = XadiaAPI.parse(ANSWER);

        List<XadiaAPI.XadiaTag> tagged = parsed.get("aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa");
        assertEquals(2, tagged.size());
        assertEquals("sniper", tagged.get(0).getType());
        assertEquals("queue dodging", tagged.get(0).getReason());
        assertEquals(Boolean.TRUE, tagged.get(0).getVerified());
        assertEquals("alt", tagged.get(1).getType(), "types are compared in lower case");
        assertNull(tagged.get(1).getVerified());
    }

    @Test
    void aPlayerXadiaDoesNotKnowIsAnsweredWithoutTags() throws Exception {
        Map<String, List<XadiaAPI.XadiaTag>> parsed = XadiaAPI.parse(ANSWER);

        assertTrue(parsed.containsKey("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb"));
        assertTrue(parsed.get("bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb").isEmpty());
        assertEquals(2, parsed.size(), "an entry without a query is skipped");
    }

    @Test
    void anythingButResultsIsBadJson() {
        assertThrows(BadJsonException.class, () -> XadiaAPI.parse("{\"error\":\"nope\"}"));
        assertThrows(BadJsonException.class, () -> XadiaAPI.parse("<html>"));
        assertFalse(XadiaAPI.normalize("A-B").contains("-"));
    }
}
