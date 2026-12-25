package tabstats.playerapi.api;

import com.sun.net.httpserver.HttpServer;
import org.apache.http.client.methods.HttpGet;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Against a server on this computer. */
class HttpTest {
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final AtomicInteger targetAsked = new AtomicInteger();
    private HttpServer server;

    @BeforeEach
    void start() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.server.setExecutor(this.pool);
        this.server.createContext("/redirect", exchange -> {
            exchange.getResponseHeaders().add("Location", url("/target"));
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        this.server.createContext("/target", exchange -> {
            this.targetAsked.incrementAndGet();
            exchange.sendResponseHeaders(200, 5);
            exchange.getResponseBody().write("hello".getBytes());
            exchange.close();
        });
        this.server.createContext("/drip", exchange -> {
            exchange.sendResponseHeaders(200, 0);
            try (OutputStream body = exchange.getResponseBody()) {
                for (int i = 0; i < 100; i++) {
                    body.write('x');
                    body.flush();
                    Thread.sleep(100L);
                }
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        });
        this.server.start();
    }

    @AfterEach
    void stop() {
        this.server.stop(0);
        this.pool.shutdownNow();
    }

    private String url(String path) {
        return "http://127.0.0.1:" + this.server.getAddress().getPort() + path;
    }

    @Test
    void aKeyIsNotCarriedAlongARedirect() throws IOException {
        for (String header : new String[]{"API-Key", "X-API-Key"}) {
            HttpGet request = new HttpGet(url("/redirect"));
            request.setHeader(header, "secret");
            assertEquals(302, Http.execute(request).status);
        }
        assertEquals(0, this.targetAsked.get());
    }

    @Test
    void withoutAKeyRedirectsAreFollowed() throws IOException {
        assertEquals("hello", Http.execute(new HttpGet(url("/redirect"))).body);
    }

    @Test
    void anAnswerThatNeverEndsIsBrokenOff() {
        long start = System.nanoTime();
        assertThrows(IOException.class, () -> Http.execute(new HttpGet(url("/drip")), 500L, 1000));
        assertTrue(System.nanoTime() - start < 5_000_000_000L);
    }

    @Test
    void anAnswerThatIsTooLongIsRefused() throws IOException {
        assertEquals("hello", Http.execute(new HttpGet(url("/target")), 5_000L, 5).body);
        assertThrows(IOException.class, () -> Http.execute(new HttpGet(url("/target")), 5_000L, 4));
    }

    /** A server that takes the connection and then says nothing, so the TLS handshake never ends. */
    @Test
    void aHandshakeWithoutAnAnswerTimesOut() throws IOException {
        try (ServerSocket silent = new ServerSocket(0, 1, InetAddress.getLoopbackAddress())) {
            long start = System.nanoTime();
            assertThrows(IOException.class, () -> Http.execute(new HttpGet("https://127.0.0.1:" + silent.getLocalPort() + "/")));
            assertTrue(System.nanoTime() - start < 15_000_000_000L, "far below the deadline for the whole answer");
        }
    }

    @Test
    void aDownloadIsWrittenOut() throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertEquals(5L, Http.download(new HttpGet(url("/redirect")), out, 5L));
        assertEquals("hello", out.toString());
    }

    @Test
    void aDownloadThatFailsIsNotTakenForAFile() {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        assertThrows(IOException.class, () -> Http.download(new HttpGet(url("/missing")), out, 1_000L));
        assertEquals(0, out.size());
        assertThrows(IOException.class, () -> Http.download(new HttpGet(url("/target")), out, 4L));
    }

    @Test
    void aDownloadThatNeverEndsIsBrokenOff() {
        long start = System.nanoTime();
        assertThrows(IOException.class, () -> Http.download(new HttpGet(url("/drip")), new ByteArrayOutputStream(), 1_000L, 500L));
        assertTrue(System.nanoTime() - start < 5_000_000_000L);
    }
}
