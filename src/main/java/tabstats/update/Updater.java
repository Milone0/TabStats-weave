package tabstats.update;

import com.google.gson.JsonElement;
import com.google.gson.JsonParseException;
import com.google.gson.JsonParser;
import org.apache.http.HttpEntity;
import org.apache.http.client.methods.CloseableHttpResponse;
import org.apache.http.client.methods.HttpGet;
import org.apache.http.util.EntityUtils;
import tabstats.playerapi.api.Http;
import tabstats.util.BuildInfo;
import tabstats.util.ChatColor;
import tabstats.util.Handler;
import tabstats.util.Log;
import tabstats.util.OwnChat;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.security.DigestInputStream;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.zip.ZipFile;

/**
 * {@code /ts checkupdate} and {@code /ts update}: asks GitHub for the latest release and, when it is
 * newer, puts its jar into the mods folder in place of this one. The running game keeps the
 * version it started with; the new one loads on the next start (see {@link ModJars}).
 */
public final class Updater {
    private static final String LATEST_RELEASE = "https://api.github.com/repos/Milone0/TabStats-weave/releases/latest";
    private static final String MINECRAFT_VERSION = "1.8.9";
    private static final String USER_AGENT = "TabStats/" + BuildInfo.VERSION;
    /** The jar is a few hundred KB; anything this big is not it. */
    private static final long MAX_JAR_BYTES = 16L * 1024L * 1024L;

    private static final AtomicBoolean BUSY = new AtomicBoolean();
    /** The version {@code /ts update} put into the mods folder, which loads on the next start. */
    private static volatile String installedVersion;

    private Updater() {
    }

    public static String currentVersion() {
        return BuildInfo.VERSION;
    }

    /** The version waiting for a restart, or null when {@code /ts update} has not installed one. */
    public static String installedVersion() {
        return installedVersion;
    }

    /** {@code /ts checkupdate}: says whether a newer release exists. Call on the client thread. */
    public static void checkUpdate() {
        runExclusive("Checking for updates...", () -> {
            Release latest = fetchLatest();
            String current = currentVersion();
            if (latest.version.equals(installedVersion)) {
                say(ChatColor.GREEN + "TabStats " + latest.version + " is installed."
                        + ChatColor.GRAY + " Restart Minecraft to use it.");
            } else if (Versions.isNewer(latest.version, current)) {
                say(ChatColor.YELLOW + "TabStats " + latest.version + " is out" + ChatColor.GRAY
                        + " (you have " + current + "). Type " + ChatColor.WHITE + "/ts update"
                        + ChatColor.GRAY + " to install it.");
            } else if (Versions.isNewer(current, latest.version)) {
                say(ChatColor.GRAY + "You have " + current + ", newer than the latest release ("
                        + latest.version + ").");
            } else {
                say(ChatColor.GREEN + "You have the latest version" + ChatColor.GRAY + " (" + current + ").");
            }
        });
    }

    /** {@code /ts update}: installs the latest release if it is newer. Call on the client thread. */
    public static void update() {
        runExclusive("Looking for a new version...", () -> {
            Release latest = fetchLatest();
            if (latest.version.equals(installedVersion)) {
                say(ChatColor.GREEN + "TabStats " + latest.version + " is already installed."
                        + ChatColor.GRAY + " Restart Minecraft to use it.");
                return;
            }

            if (!Versions.isNewer(latest.version, currentVersion())) {
                say(ChatColor.GREEN + "You have the latest version" + ChatColor.GRAY + " (" + currentVersion() + ").");
                return;
            }

            List<File> folders = ModJars.weaveModFolders(MINECRAFT_VERSION);
            File folder = ModJars.installFolder(ModJars.find(folders), currentVersion());
            if (folder == null) {
                throw new UpdateFailed("TabStats is not in " + folders.get(0)
                        + ". Download it from " + latest.pageUrl + " instead.");
            }

            say(ChatColor.GRAY + "Downloading TabStats " + latest.version + "...");
            File download = new File(folder, latest.jarName + ".download");
            try {
                download(latest, download);
                ModJars.replace(download, folder, latest.jarName, folders);
            } catch (IOException ex) {
                Log.error("Update to " + latest.version + " failed", ex);
                throw new UpdateFailed("Could not install it: " + ex.getMessage());
            } finally {
                deleteQuietly(download);
            }

            installedVersion = latest.version;
            say(ChatColor.GREEN + "TabStats " + latest.version + " is installed." + ChatColor.GRAY
                    + " Restart Minecraft to use it.");
        });
    }

    /** One check or update at a time, on a worker thread, so the game does not wait for GitHub. */
    private static void runExclusive(String startMessage, Runnable task) {
        if (!BUSY.compareAndSet(false, true)) {
            say(ChatColor.GRAY + "Already checking, one moment...");
            return;
        }

        say(ChatColor.GRAY + startMessage);
        Handler.asExecutor(() -> {
            try {
                task.run();
            } catch (UpdateFailed ex) {
                say(ChatColor.RED + ex.getMessage());
            } finally {
                BUSY.set(false);
            }
        });
    }

    private static Release fetchLatest() {
        HttpGet request = new HttpGet(LATEST_RELEASE);
        request.addHeader("Accept", "application/vnd.github+json");
        request.addHeader("User-Agent", USER_AGENT);

        try (CloseableHttpResponse response = Http.CLIENT.execute(request)) {
            int status = response.getStatusLine().getStatusCode();
            HttpEntity entity = response.getEntity();
            try {
                if (status == 403 || status == 429) {
                    throw new UpdateFailed("GitHub is limiting requests right now. Try again in a while.");
                }

                if (status != 200 || entity == null) {
                    throw new UpdateFailed("GitHub answered " + status + ". Try again later.");
                }

                JsonElement json;
                try (InputStreamReader reader = new InputStreamReader(entity.getContent(), StandardCharsets.UTF_8)) {
                    json = new JsonParser().parse(reader);
                }

                Release release = json != null && json.isJsonObject() ? Release.parse(json.getAsJsonObject()) : null;
                if (release == null) {
                    throw new UpdateFailed("The latest release on GitHub has no TabStats jar.");
                }
                return release;
            } finally {
                EntityUtils.consumeQuietly(entity);
            }
        } catch (IOException | JsonParseException ex) {
            Log.info("Update check failed: " + ex);
            throw new UpdateFailed("Could not reach GitHub. Try again later.");
        }
    }

    /**
     * Downloads the release's jar to {@code target} and checks it: the size and SHA-256 GitHub
     * gives for it, and that it is a zip holding a Weave mod with TabStats in it. A broken or
     * truncated jar must never take the place of a working one.
     */
    private static void download(Release release, File target) throws IOException {
        HttpGet request = new HttpGet(release.jarUrl);
        request.addHeader("Accept", "application/octet-stream");
        request.addHeader("User-Agent", USER_AGENT);

        MessageDigest sha256;
        try {
            sha256 = MessageDigest.getInstance("SHA-256");
        } catch (NoSuchAlgorithmException ex) {
            throw new IOException("SHA-256 is not available", ex);
        }

        long written = 0L;
        try (CloseableHttpResponse response = Http.CLIENT.execute(request)) {
            int status = response.getStatusLine().getStatusCode();
            HttpEntity entity = response.getEntity();
            try {
                if (status != 200 || entity == null) {
                    throw new IOException("download answered " + status);
                }

                try (InputStream in = new DigestInputStream(entity.getContent(), sha256);
                     OutputStream out = new FileOutputStream(target)) {
                    byte[] buffer = new byte[8192];
                    int read;
                    while ((read = in.read(buffer)) != -1) {
                        written += read;
                        if (written > MAX_JAR_BYTES) {
                            throw new IOException("download is larger than any TabStats jar");
                        }
                        out.write(buffer, 0, read);
                    }
                }
            } finally {
                EntityUtils.consumeQuietly(entity);
            }
        }

        if (release.jarSize >= 0L && written != release.jarSize) {
            throw new IOException("download is incomplete (" + written + " of " + release.jarSize + " bytes)");
        }

        if (release.jarSha256 == null) {
            Log.warn("GitHub gave no SHA-256 for " + release.jarName + " - installing it without that check");
        } else if (!release.jarSha256.equals(hex(sha256.digest()))) {
            throw new IOException("download does not match the checksum on GitHub");
        }

        try (ZipFile zip = new ZipFile(target)) {
            if (zip.getEntry("weave.mod.json") == null || zip.getEntry("tabstats/TabStats.class") == null) {
                throw new IOException("download is not a TabStats jar");
            }
        }
    }

    private static String hex(byte[] bytes) {
        StringBuilder hex = new StringBuilder(bytes.length * 2);
        for (byte b : bytes) {
            hex.append(String.format("%02x", b & 0xFF));
        }
        return hex.toString();
    }

    private static void deleteQuietly(File file) {
        try {
            Files.deleteIfExists(file.toPath());
        } catch (IOException ex) {
            Log.info("Could not delete " + file + ": " + ex);
        }
    }

    private static void say(String message) {
        Handler.onClientThread(() -> OwnChat.tell(message));
    }

    /** A failure the player is told about as it is, in red. */
    private static final class UpdateFailed extends RuntimeException {
        UpdateFailed(String message) {
            super(message);
        }
    }
}
