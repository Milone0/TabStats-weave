package tabstats.update;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ReleaseTest {
    private static final String DIGEST = "d111c5b81811d1fc492eba454093d8f421ca6afccda7271092321fa476ca9183";

    private static JsonObject json(String text) {
        return new JsonParser().parse(text).getAsJsonObject();
    }

    private static String asset(String name, String digest) {
        return "{\"name\":\"" + name + "\",\"size\":273443,"
                + (digest == null ? "" : "\"digest\":\"" + digest + "\",")
                + "\"browser_download_url\":\"https://github.com/x/releases/download/t/" + name + "\"}";
    }

    @Test
    void readsTheVersionAndTheJarOfALatestReleaseAnswer() {
        Release release = Release.parse(json("{\"tag_name\":\"v1.7.0\","
                + "\"html_url\":\"https://github.com/x/releases/tag/v1.7.0\",\"assets\":["
                + asset("TabStats-weave-1.7.0.jar", "sha256:" + DIGEST.toUpperCase()) + "]}"));

        assertNotNull(release);
        assertEquals("1.7.0", release.version);
        assertEquals("TabStats-weave-1.7.0.jar", release.jarName);
        assertEquals("https://github.com/x/releases/download/t/TabStats-weave-1.7.0.jar", release.jarUrl);
        assertEquals(273443L, release.jarSize);
        assertEquals(DIGEST, release.jarSha256);
        assertEquals("https://github.com/x/releases/tag/v1.7.0", release.pageUrl);
    }

    @Test
    void theJarNamedAfterTheVersionWinsOverSourcesAndOtherFiles() {
        Release release = Release.parse(json("{\"tag_name\":\"v1.7.0\",\"assets\":["
                + asset("TabStats-weave-1.7.0-sources.jar", null) + ","
                + asset("Install-TabStats.bat", null) + ","
                + asset("TabStats-old-name.jar", null) + ","
                + asset("TabStats-weave-1.7.0.jar", null) + "]}"));

        assertNotNull(release);
        assertEquals("TabStats-weave-1.7.0.jar", release.jarName);
        assertNull(release.jarSha256);
    }

    @Test
    void aReleaseWithoutAModJarOrTagIsNone() {
        assertNull(Release.parse(json("{\"tag_name\":\"v1.7.0\",\"assets\":["
                + asset("TabStats-weave-1.7.0-sources.jar", null) + "]}")));
        assertNull(Release.parse(json("{\"tag_name\":\"v1.7.0\"}")));
        assertNull(Release.parse(json("{\"assets\":[" + asset("TabStats-weave-1.7.0.jar", null) + "]}")));
    }

    @Test
    void digestsOtherThanSha256AreIgnored() {
        Release release = Release.parse(json("{\"tag_name\":\"v1\",\"assets\":["
                + asset("TabStats-1.jar", "sha512:abc") + "]}"));
        assertNotNull(release);
        assertNull(release.jarSha256);
    }

    @Test
    void onlyTabStatsJarsCountAsTheMod() {
        assertTrue(Release.isModJar("TabStats-1.3.0-weave.7.jar"));
        assertTrue(Release.isModJar("TabStats-weave-1.7.0.jar"));
        assertFalse(Release.isModJar("TabStats-weave-1.7.0-sources.jar"));
        assertTrue(Release.isModJar("tabstats-1.3.0.JAR"));
        assertFalse(Release.isModJar("TabStats-1.3.0-weave.7-sources.jar"));
        assertFalse(Release.isModJar("TabStats-1.3.0-weave.7.jar.download"));
        assertFalse(Release.isModJar("OtherMod-1.0.jar"));
        assertFalse(Release.isModJar("../TabStats-1.jar"));
        assertFalse(Release.isModJar(null));
    }
}
