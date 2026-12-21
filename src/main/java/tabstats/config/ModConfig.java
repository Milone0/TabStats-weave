package tabstats.config;

import tabstats.TabStats;
import tabstats.util.Handler;
import tabstats.util.Log;
import net.minecraft.client.Minecraft;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.FileReader;
import java.io.FileWriter;
import java.io.Writer;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Set;

import static tabstats.config.ModConfigNames.APIKEY;
import static tabstats.config.ModConfigNames.BED_ALERT;
import static tabstats.config.ModConfigNames.RENDER_HEADER_FOOTER;
import static tabstats.config.ModConfigNames.SHOUT;
import static tabstats.config.ModConfigNames.STAT_COLUMNS;
import static tabstats.config.ModConfigNames.STATS_SOURCE;
import static tabstats.config.ModConfigNames.TAB_SORT;
import static tabstats.config.ModConfigNames.TAG_SOURCES;
import static tabstats.config.ModConfigNames.MOD_ENABLED;
import static tabstats.config.ModConfigNames.URCHIN_API_KEY;
import static tabstats.config.ModConfigNames.XADIA_API_KEY;
import static tabstats.config.ModConfigNames.XADIA_VERIFIED_ONLY;

public class ModConfig {
    private static final String CONFIG_FILENAME = "config.json";
    private String apiKey;
    private String urchinApiKey;
    private String xadiaApiKey;
    /** Turned on in the Blacklists screen; a source counts only while its key is set as well. */
    private final Set<TagSource> tagSources = EnumSet.noneOf(TagSource.class);
    private volatile boolean xadiaVerifiedOnly = true;
    private static ModConfig instance;
    private File configFile;
    private volatile boolean renderHeaderFooter = true;
    private volatile boolean modEnabled = true;
    private volatile boolean bedAlert;
    private volatile StatsSource statsSource = StatsSource.BORDIC;
    private final StatColumnLayout statColumns = new StatColumnLayout();
    private final ShoutSettings shoutSettings = new ShoutSettings();
    private long configLastLoaded = -1L;

    public static ModConfig getInstance() {
        if (instance == null) instance = new ModConfig();
        return instance;

    }

    public synchronized String getApiKey() {
        reloadKeysFromDiskIfNeeded();
        return this.apiKey == null ? "" : this.apiKey;
    }

    public synchronized String getUrchinApiKey() {
        reloadKeysFromDiskIfNeeded();
        return this.urchinApiKey == null ? "" : this.urchinApiKey;
    }

    public synchronized String getXadiaApiKey() {
        reloadKeysFromDiskIfNeeded();
        return this.xadiaApiKey == null ? "" : this.xadiaApiKey;
    }

    public synchronized void setXadiaApiKey(String key) {
        if (!normalizeKey(key).equals(normalizeKey(this.xadiaApiKey))) {
            this.xadiaApiKey = key;
        }
    }

    public String getTagSourceKey(TagSource source) {
        return source == TagSource.XADIA ? getXadiaApiKey() : getUrchinApiKey();
    }

    public void setTagSourceKey(TagSource source, String key) {
        if (source == TagSource.XADIA) {
            setXadiaApiKey(key);
        } else {
            setUrchinApiKey(key);
        }
    }

    /** Whether tags are asked of a source: turned on, and with a key set. */
    public boolean isTagSourceActive(TagSource source) {
        synchronized (this.tagSources) {
            if (!this.tagSources.contains(source)) {
                return false;
            }
        }
        return !getTagSourceKey(source).trim().isEmpty();
    }

    /** The sources tags are asked of right now, see {@link #isTagSourceActive}. */
    public List<TagSource> getActiveTagSources() {
        List<TagSource> active = new ArrayList<>();
        for (TagSource source : TagSource.values()) {
            if (isTagSourceActive(source)) {
                active.add(source);
            }
        }
        return active;
    }

    public void setTagSourceEnabled(TagSource source, boolean enabled) {
        synchronized (this.tagSources) {
            if (enabled) {
                this.tagSources.add(source);
            } else {
                this.tagSources.remove(source);
            }
        }
    }

    /** Whether Xadia is asked for verified tags only, leaving out reports nobody has checked yet. */
    public boolean isXadiaVerifiedOnly() {
        return this.xadiaVerifiedOnly;
    }

    public void setXadiaVerifiedOnly(boolean value) {
        this.xadiaVerifiedOnly = value;
    }

    /**
     * A key was changed in config.json by hand. This usually runs on a worker thread - whichever
     * one asked for the key - so the recheck is handed to the client thread, which owns the
     * player cache, the chat reveals and the tab list.
     */
    private void onApiKeyChanged() {
        if (!isModEnabled()) {
            return;
        }

        Handler.onClientThread(() -> {
            TabStats tabStats = TabStats.getTabStats();
            if (tabStats != null && tabStats.getStatWorld() != null) {
                tabStats.getStatWorld().recheckAllPlayers();
            }
        });
    }

    public synchronized void setApiKey(String key) {
        // Only update if the key actually changed
        if (!normalizeKey(key).equals(normalizeKey(this.apiKey))) {
            this.apiKey = key;
        }
    }

    public synchronized void setUrchinApiKey(String key) {
        if (!normalizeKey(key).equals(normalizeKey(this.urchinApiKey))) {
            this.urchinApiKey = key;
        }
    }

    public boolean isRenderHeaderFooterEnabled() {
        return this.renderHeaderFooter;
    }

    public void setRenderHeaderFooterEnabled(boolean value) {
        this.renderHeaderFooter = value;
    }

    public boolean isModEnabled() {
        return this.modEnabled;
    }

    public void setModEnabled(boolean value) {
        this.modEnabled = value;
    }

    /** Whether a player of another team coming near the own bed in Bed Wars is warned about. */
    public boolean isBedAlertEnabled() {
        return this.bedAlert;
    }

    public void setBedAlertEnabled(boolean value) {
        this.bedAlert = value;
    }

    /**
     * Where stats come from. Hypixel only while a key is set - picking it requires one Hypixel
     * accepted, and a key that is cleared or rejected later hands back to Bordic.
     */
    public StatsSource getStatsSource() {
        StatsSource source = this.statsSource;
        if (source == StatsSource.HYPIXEL && getApiKey().trim().isEmpty()) {
            return StatsSource.BORDIC;
        }
        return source;
    }

    public void setStatsSource(StatsSource source) {
        this.statsSource = source == null ? StatsSource.BORDIC : source;
    }

    /** Which stat columns the tab draws, and in what order. Edited through the /tabstats GUI. */
    public StatColumnLayout getStatColumns() {
        return this.statColumns;
    }

    /** Who {@code /bw shout} reports, and whether it runs by itself. Edited through the /tabstats GUI. */
    public ShoutSettings getShoutSettings() {
        return this.shoutSettings;
    }

    private void reloadKeysFromDiskIfNeeded() {
        File file = getFile();
        if (!file.exists()) {
            return;
        }

        long modified = file.lastModified();
        if (this.apiKey == null || this.urchinApiKey == null || this.xadiaApiKey == null
                || modified != this.configLastLoaded) {
            JsonObject config = readConfig();
            this.apiKey = keyFromDisk(this.apiKey, getString(config, APIKEY));
            this.urchinApiKey = keyFromDisk(this.urchinApiKey, getString(config, URCHIN_API_KEY));
            this.xadiaApiKey = keyFromDisk(this.xadiaApiKey, getString(config, XADIA_API_KEY));
            this.configLastLoaded = modified;
        }
    }

    /**
     * A key as config.json has it now. One that differs from the key in use was edited by hand,
     * which rechecks everyone; the first read after start has nothing to differ from.
     */
    private String keyFromDisk(String current, String fresh) {
        if (current != null && !normalizeKey(fresh).equals(normalizeKey(current))) {
            onApiKeyChanged();
        }
        return fresh;
    }

    private String normalizeKey(String key) {
        return key == null ? "" : key.trim();
    }

    @SuppressWarnings("ResultOfMethodCallIgnored")
    private void makeFile() {
        File file = getFile();
        if (file.exists()) {
            return;
        }

        File parent = file.getParentFile();
        if (parent != null && !parent.exists()) {
            parent.mkdirs();
        }

        try {
            if (file.createNewFile()) {
                JsonObject defaults = new JsonObject();
                defaults.addProperty(MOD_ENABLED.toString(), true);
                defaults.addProperty(RENDER_HEADER_FOOTER.toString(), true);
                defaults.addProperty(BED_ALERT.toString(), false);
                defaults.addProperty(STATS_SOURCE.toString(), StatsSource.BORDIC.configValue());
                defaults.addProperty(APIKEY.toString(), "");
                defaults.addProperty(URCHIN_API_KEY.toString(), "");
                defaults.addProperty(XADIA_API_KEY.toString(), "");
                defaults.add(TAG_SOURCES.toString(), new JsonArray());
                defaults.addProperty(XADIA_VERIFIED_ONLY.toString(), true);
                defaults.add(STAT_COLUMNS.toString(), Handler.getGson().toJsonTree(this.statColumns.toSerializable()));
                defaults.add(TAB_SORT.toString(), new JsonObject());
                defaults.add(SHOUT.toString(), Handler.getGson().toJsonTree(this.shoutSettings.toSerializable()));

                try (FileWriter writer = new FileWriter(file)) {
                    Handler.getGson().toJson(defaults, writer);
                    writer.flush();
                }
            }
        } catch (Exception ex) {
            Log.warn("Could not create the config file " + file, ex);
        }
    }

    private synchronized void loadConfigFromFile() {
        if (!getFile().exists()) {
            makeFile();
        }

        // One parse for every setting, instead of one per setting
        JsonObject config = readConfig();
        apiKey = getString(config, APIKEY);
        urchinApiKey = getString(config, URCHIN_API_KEY);
        xadiaApiKey = getString(config, XADIA_API_KEY);
        xadiaVerifiedOnly = getBoolean(config, XADIA_VERIFIED_ONLY, true);
        loadTagSources(config);
        renderHeaderFooter = getBoolean(config, RENDER_HEADER_FOOTER, true);
        modEnabled = getBoolean(config, MOD_ENABLED, true);
        bedAlert = getBoolean(config, BED_ALERT, false);
        StatsSource storedSource = StatsSource.fromConfig(getString(config, STATS_SOURCE));
        /*
         * A config from before there was a choice: whoever already had a key kept using Hypixel,
         * and keeps doing so. Everyone else starts on Bordic, which needs nothing set up.
         */
        statsSource = storedSource != null ? storedSource
                : (apiKey == null || apiKey.trim().isEmpty() ? StatsSource.BORDIC : StatsSource.HYPIXEL);
        statColumns.loadFrom(getJsonObject(config, STAT_COLUMNS));
        statColumns.loadSortFrom(getJsonObject(config, TAB_SORT));
        shoutSettings.loadFrom(getJsonObject(config, SHOUT));
        configLastLoaded = getFile().lastModified();
    }

    /**
     * A config from before the Blacklists screen has no list: Urchin was the only source then, and
     * on whenever its key was set - so it stays on for whoever had one.
     */
    private void loadTagSources(JsonObject config) {
        JsonElement stored = config == null ? null : config.get(TAG_SOURCES.toString());
        synchronized (this.tagSources) {
            this.tagSources.clear();
            if (stored != null && stored.isJsonArray()) {
                for (JsonElement element : stored.getAsJsonArray()) {
                    TagSource source = element.isJsonPrimitive() ? TagSource.fromConfig(element.getAsString()) : null;
                    if (source != null) {
                        this.tagSources.add(source);
                    }
                }
            } else if (urchinApiKey != null && !urchinApiKey.trim().isEmpty()) {
                this.tagSources.add(TagSource.URCHIN);
            }
        }
    }

    private List<String> tagSourcesForConfig() {
        List<String> values = new ArrayList<>();
        synchronized (this.tagSources) {
            for (TagSource source : this.tagSources) {
                values.add(source.configValue());
            }
        }
        return values;
    }

    public File getFile() {
        if (configFile != null) {
            return configFile;
        }

        File folder = null;
        try {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc != null && mc.mcDataDir != null) {
                folder = new File(mc.mcDataDir, "tabstats");
            }
        } catch (Throwable ignored) {
            // ignored - we'll fall back to user home .minecraft
        }

        if (folder == null) {
            folder = new File(System.getProperty("user.home") + File.separator + ".minecraft", "tabstats");
        }

        if (!folder.exists()) {
            folder.mkdirs();
        }

        configFile = new File(folder, CONFIG_FILENAME);
        return configFile;
    }

    public void init() {
        loadConfigFromFile();
    }

    public synchronized void save() {
        LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        map.put(MOD_ENABLED.toString(), this.modEnabled);
        map.put(RENDER_HEADER_FOOTER.toString(), this.renderHeaderFooter);
        map.put(BED_ALERT.toString(), this.bedAlert);
        map.put(STATS_SOURCE.toString(), this.statsSource.configValue());
        map.put(APIKEY.toString(), this.apiKey == null ? "" : this.apiKey); // Use the internal field, not getApiKey()
        map.put(URCHIN_API_KEY.toString(), this.urchinApiKey == null ? "" : this.urchinApiKey);
        map.put(XADIA_API_KEY.toString(), this.xadiaApiKey == null ? "" : this.xadiaApiKey);
        map.put(TAG_SOURCES.toString(), tagSourcesForConfig());
        map.put(XADIA_VERIFIED_ONLY.toString(), this.xadiaVerifiedOnly);
        map.put(STAT_COLUMNS.toString(), this.statColumns.toSerializable());
        map.put(TAB_SORT.toString(), this.statColumns.sortToSerializable());
        map.put(SHOUT.toString(), this.shoutSettings.toSerializable());
        File file = getFile();
        try (Writer writer = new FileWriter(file)) {
            Handler.getGson().toJson(map, writer);
            writer.flush(); // Ensure it's written to disk
            configLastLoaded = file.lastModified();
        } catch (Exception ex) {
            // Worth a line in the log: an API key that was not written is gone after a restart
            Log.warn("Could not save the config to " + file, ex);
        }
    }

    /** The whole config file, or null when it is missing or unreadable. */
    private JsonObject readConfig() {
        File file = getFile();
        if (!file.exists()) {
            return null;
        }

        try (FileReader reader = new FileReader(file)) {
            JsonElement parsed = new JsonParser().parse(reader);
            return parsed != null && parsed.isJsonObject() ? parsed.getAsJsonObject() : null;
        } catch (Exception ex) {
            Log.warn("Could not read the config from " + file, ex);
            return null;
        }
    }

    private static String getString(JsonObject config, ModConfigNames key) {
        JsonElement element = config == null ? null : config.get(key.toString());
        return element != null && element.isJsonPrimitive() ? element.getAsString() : "";
    }

    private static JsonObject getJsonObject(JsonObject config, ModConfigNames key) {
        JsonElement element = config == null ? null : config.get(key.toString());
        return element != null && element.isJsonObject() ? element.getAsJsonObject() : null;
    }

    private static boolean getBoolean(JsonObject config, ModConfigNames key, boolean defaultValue) {
        JsonElement element = config == null ? null : config.get(key.toString());
        if (element == null || !element.isJsonPrimitive()) {
            return defaultValue;
        }

        try {
            return element.getAsBoolean();
        } catch (RuntimeException ex) {
            return defaultValue;
        }
    }
}
