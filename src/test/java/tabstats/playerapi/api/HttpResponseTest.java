package tabstats.playerapi.api;

import org.apache.http.message.BasicHeader;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HttpResponseTest {
    @Test
    void anythingButAnObjectIsNoJson() {
        assertNull(Json.parseObject("<html><body>429 Too Many Requests</body></html>"));
        assertNull(Json.parseObject("{\"cut\":"));
        assertNull(Json.parseObject("[]"));
        assertNull(Json.parseObject(""));
        assertNull(Json.parseObject(null));
        assertTrue(new Http.Response(429, "{\"message\":\"slow down\"}").json().has("message"));
    }

    @Test
    void onlyTheTwoHundredsAreASuccess() {
        assertFalse(new Http.Response(199, "").isSuccess());
        assertTrue(new Http.Response(200, "").isSuccess());
        assertTrue(new Http.Response(204, "").isSuccess());
        assertFalse(new Http.Response(300, "").isSuccess());
    }

    @Test
    void readsNumericHeadersWhateverTheirCase() {
        Http.Response response = new Http.Response(429, "",
                new BasicHeader("retry-after", " 30 "), new BasicHeader("RateLimit-Remaining", "0"));

        assertEquals(30_000L, response.headerSecondsAsMs("Retry-After"));
        assertEquals(0L, response.headerNumber("RateLimit-Remaining"));
    }

    @Test
    void aMissingOrUnreadableHeaderIsMinusOne() {
        Http.Response response = new Http.Response(429, "",
                new BasicHeader("Retry-After", "Wed, 21 Oct 2026 07:28:00 GMT"));

        assertEquals(-1L, response.headerSecondsAsMs("Retry-After"));
        assertEquals(-1L, response.headerNumber("RateLimit-Reset"));
        assertEquals(-1L, response.headerSecondsAsMs("RateLimit-Reset"));
    }
}
