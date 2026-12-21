package tabstats.playerapi.api;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import tabstats.playerapi.exception.BadJsonException;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class UrchinAPITest {
    private static final String TAGGED = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String CLEAN = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";
    private static final List<String> ASKED = Arrays.asList(TAGGED, CLEAN);

    private static JsonObject json(String text) {
        return new JsonParser().parse(text).getAsJsonObject();
    }

    @Test
    void readsTheReportsOfTheListedPlayers() throws Exception {
        Map<String, List<UrchinAPI.UrchinReport>> reports = UrchinAPI.parsePlayerReports(json("{\"players\":{\""
                + TAGGED + "\":[{\"type\":\"sniper\",\"reason\":\"queue dodging\",\"added_on\":\"2026-01-02\"},"
                + "{\"type\":\"not_a_type\"}]}}"), ASKED);

        List<UrchinAPI.UrchinReport> tagged = reports.get(TAGGED);
        assertEquals(1, tagged.size(), "unknown report types are left out");
        assertEquals(UrchinAPI.UrchinReportType.SNIPER, tagged.get(0).getType());
        assertEquals("queue dodging", tagged.get(0).getReason());
        assertEquals("2026-01-02", tagged.get(0).getAddedOn());
    }

    @Test
    void aPlayerLeftOutOfPlayersHasNoReports() throws Exception {
        Map<String, List<UrchinAPI.UrchinReport>> reports =
                UrchinAPI.parsePlayerReports(json("{\"players\":{\"" + TAGGED + "\":[]}}"), ASKED);

        assertTrue(reports.containsKey(CLEAN));
        assertTrue(reports.get(CLEAN).isEmpty());
    }

    @Test
    void anAnswerWithoutPlayersMarksNobodyClean() {
        assertThrows(BadJsonException.class, () -> UrchinAPI.parsePlayerReports(json("{}"), ASKED));
        assertThrows(BadJsonException.class, () -> UrchinAPI.parsePlayerReports(json("{\"success\":true}"), ASKED));
    }

    @Test
    void playersThatIsNoObjectMarksNobodyClean() {
        assertThrows(BadJsonException.class, () -> UrchinAPI.parsePlayerReports(json("{\"players\":[]}"), ASKED));
        assertThrows(BadJsonException.class, () -> UrchinAPI.parsePlayerReports(json("{\"players\":null}"), ASKED));
    }

    @Test
    void anErrorPageIsNoJsonObject() {
        assertNull(UrchinAPI.parseObject("<html><body>429 Too Many Requests</body></html>"));
        assertNull(UrchinAPI.parseObject(""));
        assertNull(UrchinAPI.parseObject("[]"));
        assertTrue(UrchinAPI.parseObject("{\"message\":\"slow down\"}").has("message"));
    }

    @Test
    void noAnswerAtAllMarksNobodyClean() {
        assertThrows(BadJsonException.class, () -> UrchinAPI.parsePlayerReports(null, ASKED));
    }
}
