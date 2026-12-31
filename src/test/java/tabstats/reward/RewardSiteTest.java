package tabstats.reward;

import com.sun.net.httpserver.HttpExchange;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tabstats.config.RewardRanking;

import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Against a server on this computer that wants what Hypixel's wants. */
class RewardSiteTest {
    private static final String CARDS = "\"rewards\":["
            + "{\"reward\":\"tokens\",\"gameType\":\"DUELS\",\"rarity\":\"COMMON\",\"amount\":3000},"
            + "{\"reward\":\"housing_package\",\"rarity\":\"RARE\",\"package\":\"specialoccasion_reward_card_skull_rubik\\'s_cube\"},"
            + "{\"reward\":\"experience\",\"rarity\":\"COMMON\",\"amount\":10000}]";

    private final AtomicReference<String> claimed = new AtomicReference<>();
    /** Every header the website got, as {@code name: value}. */
    private final List<String> headers = new CopyOnWriteArrayList<>();
    private volatile int claimStatus = 200;
    private HttpServer server;
    private RewardSite site;

    private static String page(String data) {
        return "<script>window.securityToken = \"to/k+en\";\nwindow.appData = '{" + data + "}';\nwindow.i18n = {\n\"a\": \"b\"};</script>";
    }

    private static String offer(String more) {
        return page(CARDS + ",\"id\":\"3f6c7218\",\"activeAd\":2," + more);
    }

    @BeforeEach
    void start() throws IOException {
        this.server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        this.server.createContext("/claim-reward/3f6c7218", exchange -> {
            keepHeaders(exchange);
            byte[] body = offer("\"skippable\":true").getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Set-Cookie", "_csrf=secret; Path=/");
            exchange.sendResponseHeaders(200, body.length);
            exchange.getResponseBody().write(body);
            exchange.close();
        });
        this.server.createContext("/claim-reward/claim", exchange -> {
            keepHeaders(exchange);
            this.claimed.set(exchange.getRequestMethod() + " " + exchange.getRequestURI().getRawQuery()
                    + " " + exchange.getRequestHeaders().getFirst("Cookie"));
            exchange.sendResponseHeaders(this.claimStatus, -1);
            exchange.close();
        });
        this.server.start();
        this.site = new RewardSite("http://127.0.0.1:" + this.server.getAddress().getPort() + "/claim-reward/");
    }

    private void keepHeaders(HttpExchange exchange) {
        exchange.getRequestHeaders().forEach((name, values) -> values.forEach(value -> this.headers.add(name + ": " + value)));
    }

    @AfterEach
    void stop() {
        this.server.stop(0);
    }

    @Test
    void aCardIsClaimedWithTheTokenAndTheCookieOfItsPage() throws IOException {
        RewardSite.Offer offer = this.site.load("3f6c7218");
        assertEquals(3, offer.cards.size());
        this.site.claim(offer, RewardCard.best(offer.cards, new RewardRanking()));
        assertEquals("POST option=2&id=3f6c7218&activeAd=2&_csrf=to%2Fk%2Ben&watchedFallback=false _csrf=secret", this.claimed.get());
    }

    @Test
    void theWebsiteSeesABrowserAndNotTheMod() throws IOException {
        this.site.claim(this.site.load("3f6c7218"), 0);
        String all = String.join("\n", this.headers);
        assertEquals(2, this.headers.stream().filter(header -> header.startsWith("User-agent: Mozilla/5.0 ")).count(), all);
        assertFalse(all.matches("(?is).*(tabstats|java|apache|httpclient).*"), all);
    }

    @Test
    void aCardThatWasNotClaimedIsNotTakenForOne() throws IOException {
        RewardSite.Offer offer = this.site.load("3f6c7218");
        this.claimStatus = 400;
        assertTrue(assertThrows(IOException.class, () -> this.site.claim(offer, 0)).getMessage().contains("400"));
        this.claimStatus = 503;
        assertTrue(assertThrows(IOException.class, () -> this.site.claim(offer, 0)).getMessage().contains("503"));
    }

    @Test
    void whoHasToWatchTheVideoWaitsForAsLongAsItRuns() throws IOException {
        assertEquals(0L, RewardSite.parse("a", offer("\"skippable\":true,\"ad\":{\"duration\":25,\"link\":\"x\"}")).adMs);
        assertEquals(25_000L, RewardSite.parse("a", offer("\"skippable\":false,\"ad\":{\"duration\":25,\"link\":\"x\"}")).adMs);
        assertEquals(30_000L, RewardSite.parse("a", offer("\"skippable\":false")).adMs);
    }

    /** The first is what the website answered for a used link on 2026-12-30. */
    @Test
    void aPageWithoutCardsIsAnError() {
        String used = "window.appData = '{\"error\":\"This link either never existed or has already expired.\",\"id\":\"3f6c7218\"}';";
        assertTrue(assertThrows(IOException.class, () -> RewardSite.parse("a", used)).getMessage().contains("expired"));
        for (String page : new String[]{"", "<html>", page("\"rewards\":[]"), page(""), "window.appData = 'no json';"}) {
            assertThrows(IOException.class, () -> RewardSite.parse("a", page), page);
        }
    }

    @Test
    void anEmptyErrorIsNone() throws IOException {
        assertEquals(3, RewardSite.parse("a", offer("\"error\":null")).cards.size());
    }

    @Test
    void aLongPageIsRead() throws IOException {
        StringBuilder text = new StringBuilder("\"skippable\":true,\"x\":\"");
        for (int i = 0; i < 100_000; i++) {
            text.append("a\\'");
        }
        assertEquals(3, RewardSite.parse("a", offer(text.append('"').toString())).cards.size());
    }
}
