package tabstats.playerapi.api;

import com.google.gson.JsonObject;
import org.apache.http.Header;
import org.apache.http.HttpEntity;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.impl.conn.PoolingHttpClientConnectionManager;
import org.apache.http.util.EntityUtils;

import java.io.IOException;
import java.nio.charset.StandardCharsets;

/**
 * The one HTTP client every API talks through. The timeouts matter more than anything else here:
 * without them a single hung connection would hold a worker thread for good.
 */
public final class Http {
    private static final int TIMEOUT_MS = 5_000;

    public static final CloseableHttpClient CLIENT;

    static {
        PoolingHttpClientConnectionManager connections = new PoolingHttpClientConnectionManager();
        connections.setMaxTotal(32);
        connections.setDefaultMaxPerRoute(16);

        CLIENT = HttpClients.custom()
                .setConnectionManager(connections)
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectTimeout(TIMEOUT_MS)
                        .setSocketTimeout(TIMEOUT_MS)
                        .setConnectionRequestTimeout(TIMEOUT_MS)
                        .build())
                .build();
    }

    private Http() {
    }

    /**
     * Sends the request and reads the whole answer, whatever its status: what a 403 or a 404
     * means differs from API to API, so that is left to the caller. Blocks; run it off the
     * client thread.
     *
     * @throws IOException when there was no answer, or it broke off
     */
    public static Response execute(HttpUriRequest request) throws IOException {
        try (CloseableHttpResponse response = CLIENT.execute(request)) {
            HttpEntity entity = response.getEntity();
            byte[] body = entity == null ? null : EntityUtils.toByteArray(entity);
            return new Response(response.getStatusLine().getStatusCode(),
                    body == null ? "" : new String(body, StandardCharsets.UTF_8), response.getAllHeaders());
        }
    }

    /** An answer read to its end, so there is nothing left to close. */
    public static final class Response {
        public final int status;
        /** Never null; empty when the answer had no body. */
        public final String body;
        private final Header[] headers;

        Response(int status, String body, Header... headers) {
            this.status = status;
            this.body = body;
            this.headers = headers;
        }

        public boolean isSuccess() {
            return this.status >= 200 && this.status < 300;
        }

        /** The body as a JSON object, or null when it is anything else. */
        public JsonObject json() {
            return Json.parseObject(this.body);
        }

        /** A numeric header, or -1 when it is missing or not a number. */
        long headerNumber(String name) {
            for (Header header : this.headers) {
                if (header.getName().equalsIgnoreCase(name)) {
                    try {
                        return Long.parseLong(header.getValue().trim());
                    } catch (NumberFormatException ex) {
                        return -1L;
                    }
                }
            }
            return -1L;
        }

        /** A header given in seconds, in milliseconds; -1 when it is missing or not a number. */
        long headerSecondsAsMs(String name) {
            return Math.max(-1L, headerNumber(name) * 1000L);
        }
    }
}
