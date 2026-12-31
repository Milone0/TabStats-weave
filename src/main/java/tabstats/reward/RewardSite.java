package tabstats.reward;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.client.methods.HttpPost;
import org.apache.http.client.methods.HttpUriRequest;
import tabstats.playerapi.api.Http;
import tabstats.playerapi.api.Json;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The page behind a daily reward link, asked the way its own script does: the page holds the cards
 * and a token, and a card is picked by sending both back. The token belongs to a cookie that comes
 * with the page, which the client of {@link Http} keeps.
 *
 * <p>Blocks; not for the client thread.
 */
final class RewardSite {
    static final String URL = "https://rewards.hypixel.net/claim-reward/";
    /** The website gets to see a browser, not the mod: Firefox on Windows. */
    private static final String USER_AGENT = "Mozilla/5.0 (Windows NT 10.0; Win64; x64; rv:162.0) Gecko/20100101 Firefox/162.0";

    private static final Pattern DATA = Pattern.compile("window\\.appData\\s*=\\s*'([^'\\\\]*+(?:\\\\.[^'\\\\]*+)*+)'");
    private static final Pattern TOKEN = Pattern.compile("window\\.securityToken\\s*=\\s*[\"']([^\"']+)[\"']");
    /** How long the video runs when the page does not say. */
    private static final int DEFAULT_AD_SECONDS = 30;
    private static final int MAX_AD_SECONDS = 600;

    /** Where the pages are; another one only in the tests. */
    private final String url;

    RewardSite(String url) {
        this.url = url;
    }

    /** What the page behind a link has to offer. */
    static final class Offer {
        final List<RewardCard> cards;
        /** How long the video before the cards takes. 0 for players with a rank, who may skip it. */
        final long adMs;
        private final String id;
        private final String activeAd;
        private final String token;

        private Offer(List<RewardCard> cards, long adMs, String id, String activeAd, String token) {
            this.cards = cards;
            this.adMs = adMs;
            this.id = id;
            this.activeAd = activeAd;
            this.token = token;
        }
    }

    /** @throws IOException with a message for the player when there is nothing to pick from */
    Offer load(String id) throws IOException {
        HttpGet request = new HttpGet(this.url + id);
        request.setHeader("Accept", "text/html,application/xhtml+xml,application/xml;q=0.9,*/*;q=0.8");
        Http.Response response = send(request);
        if (!response.isSuccess()) {
            throw new IOException("the website answered " + response.status);
        }
        return parse(id, response.body);
    }

    static Offer parse(String id, String page) throws IOException {
        Matcher data = DATA.matcher(page);
        JsonObject json = data.find() ? Json.parseObject(data.group(1).replaceAll("\\\\(.)", "$1")) : null;
        if (json == null) {
            throw new IOException("the website looks different than expected");
        }
        JsonElement error = json.get("error");
        if (error != null && !error.isJsonNull()) {
            throw new IOException("the link has expired or was used already");
        }

        List<RewardCard> cards = new ArrayList<>();
        JsonElement rewards = json.get("rewards");
        if (rewards != null && rewards.isJsonArray()) {
            for (JsonElement reward : rewards.getAsJsonArray()) {
                // One that is none keeps its place, as a card is picked by its number
                cards.add(RewardCard.of(reward.isJsonObject() ? reward.getAsJsonObject() : new JsonObject()));
            }
        }
        Matcher token = TOKEN.matcher(page);
        if (cards.isEmpty() || !token.find()) {
            throw new IOException("the website looks different than expected");
        }

        return new Offer(cards, adMs(json), id, String.valueOf(number(json, "activeAd", 0)), token.group(1));
    }

    private static long adMs(JsonObject json) {
        JsonElement skippable = json.get("skippable");
        if (skippable != null && skippable.isJsonPrimitive() && skippable.getAsBoolean()) {
            return 0L;
        }
        JsonElement ad = json.get("ad");
        int seconds = ad != null && ad.isJsonObject()
                ? number(ad.getAsJsonObject(), "duration", DEFAULT_AD_SECONDS) : DEFAULT_AD_SECONDS;
        return Math.max(0, Math.min(MAX_AD_SECONDS, seconds)) * 1000L;
    }

    private static int number(JsonObject json, String name, int otherwise) {
        try {
            return (int) json.get(name).getAsDouble();
        } catch (RuntimeException ex) {
            return otherwise;
        }
    }

    /** @throws IOException with a message for the player when the card was not picked */
    void claim(Offer offer, int card) throws IOException {
        HttpPost request = new HttpPost(this.url + "claim?option=" + card + "&id=" + encode(offer.id)
                + "&activeAd=" + encode(offer.activeAd) + "&_csrf=" + encode(offer.token) + "&watchedFallback=false");
        request.setHeader("Accept", "*/*");
        request.setHeader("Referer", this.url + offer.id);
        Http.Response response = send(request);
        if (!response.isSuccess()) {
            throw new IOException("the website answered " + response.status + ", the link may have been used already");
        }
    }

    private static Http.Response send(HttpUriRequest request) throws IOException {
        request.setHeader("User-Agent", USER_AGENT);
        request.setHeader("Accept-Language", "en-US,en;q=0.5");
        return Http.execute(request);
    }

    private static String encode(String value) throws UnsupportedEncodingException {
        return URLEncoder.encode(value, "UTF-8");
    }
}
