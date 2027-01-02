package tabstats.playerapi.api;

import com.google.common.io.ByteStreams;
import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.google.gson.JsonObject;
import org.apache.http.Header;
import org.apache.http.HttpEntity;
import org.apache.http.HttpRequest;
import org.apache.http.HttpResponse;
import org.apache.http.ProtocolException;
import org.apache.http.client.config.RequestConfig;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpUriRequest;
import org.apache.http.config.SocketConfig;
import org.apache.http.impl.client.CloseableHttpClient;
import org.apache.http.impl.client.DefaultRedirectStrategy;
import org.apache.http.impl.client.HttpClients;
import org.apache.http.impl.conn.PoolingHttpClientConnectionManager;
import org.apache.http.protocol.HttpContext;

import tabstats.recorder.Recorder;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;

/**
 * The one HTTP client every API talks through. The timeouts matter more than anything else here:
 * without them a single hung connection would hold a worker thread for good.
 */
public final class Http {
    private static final int TIMEOUT_MS = 5_000;
    /** How long an answer may take as a whole: the timeout above starts over with every byte that arrives. */
    private static final long DEADLINE_MS = 30_000L;
    /** A file is larger than an answer, and may come over a slow line. */
    private static final long DOWNLOAD_DEADLINE_MS = 5L * 60_000L;
    /** Far above any real answer, a batch of a hundred players included. */
    private static final int MAX_BODY_BYTES = 64 * 1024 * 1024;
    /** The headers an API key is sent in. One that is missing here would follow a redirect. */
    static final String API_KEY = "API-Key";
    static final String X_API_KEY = "X-API-Key";
    private static final String[] KEY_HEADERS = {API_KEY, X_API_KEY};
    private static final ScheduledExecutorService WATCHDOG = Executors.newSingleThreadScheduledExecutor(
            new ThreadFactoryBuilder().setNameFormat("TabStats-Watchdog").setDaemon(true).build());

    private static final CloseableHttpClient CLIENT;

    static {
        PoolingHttpClientConnectionManager connections = new PoolingHttpClientConnectionManager();
        connections.setMaxTotal(32);
        connections.setDefaultMaxPerRoute(16);
        /*
         * The request's own timeout only counts once the connection stands. The httpclient 4.3.3 of
         * Minecraft 1.8.9 would wait for the TLS handshake without any limit.
         */
        connections.setDefaultSocketConfig(SocketConfig.custom().setSoTimeout(TIMEOUT_MS).build());

        CLIENT = HttpClients.custom()
                .setConnectionManager(connections)
                .setDefaultRequestConfig(RequestConfig.custom()
                        .setConnectTimeout(TIMEOUT_MS)
                        .setSocketTimeout(TIMEOUT_MS)
                        .setConnectionRequestTimeout(TIMEOUT_MS)
                        .build())
                .setRedirectStrategy(new DefaultRedirectStrategy() {
                    /** A redirect takes every header along, and so would hand the key to whoever it points at. */
                    @Override
                    public boolean isRedirected(HttpRequest request, HttpResponse response, HttpContext context)
                            throws ProtocolException {
                        return !carriesKey(request) && super.isRedirected(request, response, context);
                    }
                })
                .build();
    }

    private Http() {
    }

    private static boolean carriesKey(HttpRequest request) {
        for (String header : KEY_HEADERS) {
            if (request.containsHeader(header)) {
                return true;
            }
        }
        return false;
    }

    /**
     * Sends the request and reads the whole answer, whatever its status: what a 403 or a 404
     * means differs from API to API, so that is left to the caller. Blocks; run it off the
     * client thread.
     *
     * @throws IOException when there was no answer, it broke off, or it was too long or too slow
     */
    public static Response execute(HttpUriRequest request) throws IOException {
        return execute(request, DEADLINE_MS, MAX_BODY_BYTES);
    }

    static Response execute(HttpUriRequest request, long deadlineMs, int maxBytes) throws IOException {
        return send(request, deadlineMs, response -> new Response(response.getStatusLine().getStatusCode(),
                read(response.getEntity(), maxBytes), response.getAllHeaders()));
    }

    /**
     * Writes the file a request answers with to {@code out}, which stays open. Blocks.
     *
     * @return its length
     * @throws IOException when there was no file, it broke off, or it was too long or too slow
     */
    public static long download(HttpUriRequest request, OutputStream out, long maxBytes) throws IOException {
        return download(request, out, maxBytes, DOWNLOAD_DEADLINE_MS);
    }

    static long download(HttpUriRequest request, OutputStream out, long maxBytes, long deadlineMs) throws IOException {
        return send(request, deadlineMs, response -> {
            int status = response.getStatusLine().getStatusCode();
            HttpEntity entity = response.getEntity();
            if (status != 200 || entity == null) {
                throw new IOException("download answered " + status);
            }

            long length = ByteStreams.copy(ByteStreams.limit(entity.getContent(), maxBytes + 1L), out);
            if (length > maxBytes) {
                throw new IOException("download is longer than " + maxBytes + " bytes");
            }
            return length;
        });
    }

    private interface Reader<T> {
        T read(HttpResponse response) throws IOException;
    }

    private static <T> T send(HttpUriRequest request, long deadlineMs, Reader<T> reader) throws IOException {
        ScheduledFuture<?> deadline = WATCHDOG.schedule(request::abort, deadlineMs, TimeUnit.MILLISECONDS);
        long start = System.currentTimeMillis();
        int status = 0;
        String error = null;
        try (CloseableHttpResponse response = CLIENT.execute(request)) {
            status = response.getStatusLine().getStatusCode();
            return reader.read(response);
        } catch (IOException ex) {
            error = ex.toString();
            throw ex;
        } finally {
            deadline.cancel(false);
            if (Recorder.isOn()) {
                // Never the headers: they hold the API keys
                Recorder.write("http", "url", request.getURI(), "status", status,
                        "ms", System.currentTimeMillis() - start, "error", error);
            }
        }
    }

    private static String read(HttpEntity entity, int maxBytes) throws IOException {
        InputStream in = entity == null ? null : entity.getContent();
        if (in == null) {
            return "";
        }

        byte[] body = ByteStreams.toByteArray(ByteStreams.limit(in, maxBytes + 1L));
        if (body.length > maxBytes) {
            // Not closed, which would read it to its end: closing the response drops the connection
            throw new IOException("Answer longer than " + maxBytes + " bytes");
        }
        in.close();
        return new String(body, StandardCharsets.UTF_8);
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
