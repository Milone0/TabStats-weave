package tabstats.update;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.Locale;

/**
 * A GitHub release of the mod, read from the API's {@code releases/latest} answer: its version,
 * and the jar attached to it.
 */
public final class Release {
    public final String version;
    public final String pageUrl;
    /** File name of the jar, e.g. {@code TabStats-weave-1.7.0.jar}. */
    public final String jarName;
    public final String jarUrl;
    public final long jarSize;
    /** Lowercase hex SHA-256 of the jar as GitHub computed it, or null when GitHub sent none. */
    public final String jarSha256;

    Release(String version, String pageUrl, String jarName, String jarUrl, long jarSize, String jarSha256) {
        this.version = version;
        this.pageUrl = pageUrl;
        this.jarName = jarName;
        this.jarUrl = jarUrl;
        this.jarSize = jarSize;
        this.jarSha256 = jarSha256;
    }

    /**
     * @return the release, or null when the answer has no tag or no mod jar attached. A sources
     *         jar does not count: Weave would load it as a mod without classes.
     */
    public static Release parse(JsonObject release) {
        String tag = string(release, "tag_name");
        if (tag == null) {
            return null;
        }

        String version = Versions.fromTag(tag);
        JsonObject jar = null;
        JsonElement assets = release.get("assets");
        if (assets instanceof JsonArray) {
            String expected = jarNameOf(version);
            for (JsonElement element : (JsonArray) assets) {
                if (!element.isJsonObject()) {
                    continue;
                }

                JsonObject asset = element.getAsJsonObject();
                String name = string(asset, "name");
                if (!isModJar(name) || string(asset, "browser_download_url") == null) {
                    continue;
                }

                if (expected.equals(name)) {
                    jar = asset;
                    break;
                }

                if (jar == null) {
                    jar = asset;
                }
            }
        }

        if (jar == null) {
            return null;
        }

        long size = jar.has("size") && jar.get("size").isJsonPrimitive() ? jar.get("size").getAsLong() : -1L;
        return new Release(version, string(release, "html_url"), string(jar, "name"),
                string(jar, "browser_download_url"), size, sha256(string(jar, "digest")));
    }

    /** What the build names the jar of a version. */
    static String jarNameOf(String version) {
        return "TabStats-weave-" + version + ".jar";
    }

    /**
     * {@code TabStats-<anything>.jar}, but not a sources or javadoc jar. That takes in the jars
     * from before 1.7.0, named like {@code TabStats-1.3.0-weave.9.jar}, so an update removes them.
     */
    static boolean isModJar(String name) {
        if (name == null || name.contains("/") || name.contains("\\")) {
            return false;
        }

        String lower = name.toLowerCase(Locale.ROOT);
        return lower.startsWith("tabstats-") && lower.endsWith(".jar")
                && !lower.endsWith("-sources.jar") && !lower.endsWith("-javadoc.jar");
    }

    /** GitHub writes the digest as {@code sha256:<hex>}; any other algorithm is ignored. */
    private static String sha256(String digest) {
        if (digest == null || !digest.toLowerCase(Locale.ROOT).startsWith("sha256:")) {
            return null;
        }

        String hex = digest.substring("sha256:".length()).trim().toLowerCase(Locale.ROOT);
        return hex.matches("[0-9a-f]{64}") ? hex : null;
    }

    private static String string(JsonObject object, String key) {
        JsonElement value = object.get(key);
        return value != null && value.isJsonPrimitive() ? value.getAsString() : null;
    }
}
