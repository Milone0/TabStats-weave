package tabstats.playerapi.api;

import org.junit.jupiter.api.Test;
import tabstats.playerapi.exception.ApiRequestException;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class PingAPITest {
    @Test
    void theNewestDayWinsWhateverTheOrder() throws ApiRequestException {
        String body = "{\"success\":true,\"data\":["
                + "{\"day\":\"2026-12-08\",\"timestamp\":1796767740481,\"min\":64,\"avg\":142,\"max\":854},"
                + "{\"day\":\"2026-12-12\",\"timestamp\":1797068803376,\"min\":107,\"avg\":126,\"max\":153},"
                + "{\"day\":\"2026-12-06\",\"timestamp\":1796588209854,\"min\":103,\"avg\":128,\"max\":152}"
                + "]}";

        assertEquals(126, PingAPI.parseAveragePing(body));
    }

    @Test
    void aFractionalAverageIsRounded() throws ApiRequestException {
        assertEquals(43, PingAPI.parseAveragePing(
                "{\"success\":true,\"data\":[{\"timestamp\":1,\"avg\":42.6}]}"));
    }

    @Test
    void brokenDaysAreSkipped() throws ApiRequestException {
        String body = "{\"success\":true,\"data\":["
                + "{\"timestamp\":5,\"avg\":null},"
                + "{\"timestamp\":4,\"avg\":\"fast\"},"
                + "{\"timestamp\":3,\"avg\":0},"
                + "\"nonsense\","
                + "{\"timestamp\":2,\"avg\":90}"
                + "]}";

        assertEquals(90, PingAPI.parseAveragePing(body));
    }

    @Test
    void nothingUsableMeansNoData() throws ApiRequestException {
        assertEquals(PingAPI.NO_DATA, PingAPI.parseAveragePing("{\"success\":false,\"cause\":\"No data found [uuid]\"}"));
        assertEquals(PingAPI.NO_DATA, PingAPI.parseAveragePing("{\"success\":true,\"data\":[]}"));
        assertEquals(PingAPI.NO_DATA, PingAPI.parseAveragePing("{\"success\":true}"));
    }

    @Test
    void anErrorPageIsNoAnswerSoItIsNotRememberedAsNoData() {
        assertThrows(ApiRequestException.class, () -> PingAPI.parseAveragePing("<html>502</html>"));
        assertThrows(ApiRequestException.class, () -> PingAPI.parseAveragePing(""));
    }
}
