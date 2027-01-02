package tabstats.config;

import tabstats.TabStats;
import tabstats.playerapi.api.BlacklistTags;
import tabstats.util.ChatColor;
import tabstats.util.Handler;
import tabstats.util.Log;
import tabstats.util.OwnChat;
import tabstats.util.PlayerNames;
import net.minecraft.client.Minecraft;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.File;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.nio.file.attribute.PosixFileAttributeView;
import java.nio.file.attribute.PosixFilePermission;
import java.nio.file.attribute.PosixFilePermissions;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static tabstats.config.ModConfigNames.APIKEY;
import static tabstats.config.ModConfigNames.AUTO_CLAIM;
import static tabstats.config.ModConfigNames.AUTO_REQUEUE;
import static tabstats.config.ModConfigNames.BED_ALERT;
import static tabstats.config.ModConfigNames.MENTION_STATS;
import static tabstats.config.ModConfigNames.NAME_COMPLETION;
import static tabstats.config.ModConfigNames.NICKS;
import static tabstats.config.ModConfigNames.OBSIDIAN_ALERT;
import static tabstats.config.ModConfigNames.RANK;
import static tabstats.config.ModConfigNames.RECORD;
import static tabstats.config.ModConfigNames.RENDER_HEADER_FOOTER;
import static tabstats.config.ModConfigNames.REWARD_RANKING;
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
    private static final ModConfigNames[] KEYS = {APIKEY, URCHIN_API_KEY, XADIA_API_KEY};
    private static final String CONFIG_FILENAME = "config.json";
    /** Appended to the name of a config.json that could not be read, for the copy kept of it. */
    static final String UNREADABLE_COPY_SUFFIX = ".broken";
    /** Reads of a file that is locked for a moment, e.g. by a virus scanner, before the start goes on without it. */
    private static final int START_READ_ATTEMPTS = 4;
    private static final long START_READ_PAUSE_MS = 100L;
    private static final long RETRY_MS = 5_000L;
    /** Retries in a row that fail before the player is told: a short lock is made up for unnoticed. */
    static final int FAILED_RETRIES_BEFORE_TELLING = 3;

    private volatile String apiKey;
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
    private volatile boolean obsidianAlert;
    private volatile boolean mentionStats = true;
    private volatile boolean nameCompletion = true;
    private volatile boolean autoClaim;
    private volatile HypixelRank rank;
    private final RewardRanking rewardRanking = new RewardRanking();
    /** The nick each account was last seen under, by its UUID. */
    private final Map<String, String> nicks = new ConcurrentHashMap<>();
    private volatile boolean recording;
    private volatile StatsSource statsSource = StatsSource.BORDIC;
    private final StatColumnLayout statColumns = new StatColumnLayout();
    private final ShoutSettings shoutSettings = new ShoutSettings();
    private final RequeueSettings requeueSettings = new RequeueSettings();
    private long configLastLoaded = -1L;
    /** What config.json held when it was last read or written; null when that was no valid JSON. */
    private JsonObject onDisk;
    /** The settings in use when they were last read or written, to tell which were changed since. */
    private JsonObject lastInUse;
    /** Whether the settings came from config.json. Until then they are only defaults, and never saved over it. */
    private boolean settingsRead;
    /** A save that is still to be made up for, because config.json could not be read or written. */
    private boolean savePending;
    private boolean retryScheduled;
    private int failedRetries;
    /** Whether the player was told about the lock going on right now. */
    private boolean lockTold;
    /** Keep a file that stays locked from filling the log. */
    private boolean readFailureLogged;
    private boolean writeFailureLogged;
    /** Keys set in the menu and not saved yet: what config.json says about them is out of date. */
    private final Set<ModConfigNames> unsavedKeys = EnumSet.noneOf(ModConfigNames.class);

    {
        this.shoutSettings.setLacking(this::isLacking);
        this.requeueSettings.setLacking(this::isLacking);
    }

    private ModConfig() {
    }

    /** A config kept in {@code configFile} rather than in the game folder, for the tests. */
    ModConfig(File configFile) {
        this.configFile = configFile;
    }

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
            this.unsavedKeys.add(XADIA_API_KEY);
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
        return isTagSourceEnabled(source) && !getTagSourceKey(source).trim().isEmpty();
    }

    private boolean isTagSourceEnabled(TagSource source) {
        synchronized (this.tagSources) {
            return this.tagSources.contains(source);
        }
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
     * player cache, the chat reveals and the tab list. Also while the mod is off, or the old stats
     * would still be there once it is back on.
     *
     * <p>Through the scheduler, as the caller holds the lock of this config: Minecraft runs the
     * tasks of the client thread under a lock of its own, and one of them may be waiting for this one.
     */
    private void onApiKeyChanged() {
        Handler.scheduleOnClientThread(() -> {
            TabStats tabStats = TabStats.getTabStats();
            if (tabStats != null && tabStats.getStatWorld() != null) {
                tabStats.getStatWorld().recheckAllPlayers();
            }
        }, 0L);
    }

    public synchronized void setApiKey(String key) {
        // Only update if the key actually changed
        if (!normalizeKey(key).equals(normalizeKey(this.apiKey))) {
            this.apiKey = key;
            this.unsavedKeys.add(APIKEY);
        }
    }

    public synchronized void setUrchinApiKey(String key) {
        if (!normalizeKey(key).equals(normalizeKey(this.urchinApiKey))) {
            this.urchinApiKey = key;
            this.unsavedKeys.add(URCHIN_API_KEY);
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

    /** Whether another team placing obsidian in Bed Wars is told about in the chat. */
    public boolean isObsidianAlertEnabled() {
        return this.obsidianAlert;
    }

    public void setObsidianAlertEnabled(boolean value) {
        this.obsidianAlert = value;
    }

    /** Whether the stats of whoever names the player in the main lobby of a gamemode are written into the chat. */
    public boolean isMentionStatsEnabled() {
        return this.mentionStats;
    }

    public void setMentionStatsEnabled(boolean value) {
        this.mentionStats = value;
    }

    /** Whether names are offered while typing in the chat, to be filled in with Tab. */
    public boolean isNameCompletionEnabled() {
        return this.nameCompletion;
    }

    public void setNameCompletionEnabled(boolean value) {
        this.nameCompletion = value;
    }

    /** Whether the rewards of the Delivery Man are picked up when the player opens his menu. */
    public boolean isAutoClaimEnabled() {
        return this.autoClaim;
    }

    /** Stays off without a {@link #getRank rank}. */
    public void setAutoClaimEnabled(boolean value) {
        this.autoClaim = value && this.rank != null;
    }

    /** The rank the player says they have, which decides what the Delivery Man has for them; null until one is chosen. */
    public HypixelRank getRank() {
        return this.rank;
    }

    public void setRank(HypixelRank value) {
        this.rank = value;
    }

    /** Which of the three cards of a daily reward is picked. Edited through the /tabstats GUI. */
    public RewardRanking getRewardRanking() {
        return this.rewardRanking;
    }

    /** The nick an account was last seen taking, or null when it has none. */
    public String getNick(String account) {
        return this.nicks.get(account);
    }

    /** @param nick null when it was reset */
    public void setNick(String account, String nick) {
        if (nick == null) {
            this.nicks.remove(account);
        } else {
            this.nicks.put(account, nick);
        }
    }

    /** Whether everything is written to a file, to look for bugs in it. */
    public boolean isRecording() {
        return this.recording;
    }

    public void setRecording(boolean value) {
        this.recording = value;
    }

    /**
     * Where stats come from. Hypixel only while a key is set - picking it requires one Hypixel
     * accepted, and a key that is cleared or rejected later hands back to Bordic.
     */
    public StatsSource getStatsSource() {
        return this.statsSource == StatsSource.HYPIXEL ? sourceWith(getApiKey()) : StatsSource.BORDIC;
    }

    private static StatsSource sourceWith(String apiKey) {
        return apiKey == null || apiKey.trim().isEmpty() ? StatsSource.BORDIC : StatsSource.HYPIXEL;
    }

    /** As {@link #getStatsSource} has it, but without a lock: the rules ask this under theirs, which a save takes the other way round. */
    private boolean isLacking(String stat) {
        return (this.statsSource == StatsSource.HYPIXEL ? sourceWith(this.apiKey) : StatsSource.BORDIC).lacks(stat);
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

    /** Whether, and because of whom, a pre-game lobby is left for another one. Edited through the /tabstats GUI. */
    public RequeueSettings getRequeueSettings() {
        return this.requeueSettings;
    }

    /**
     * Takes over keys edited in config.json by hand, except for those set in the menu since.
     *
     * @return false when the file could not be read at all, so may hold keys not known here
     */
    private boolean reloadKeysFromDiskIfNeeded() {
        File file = getFile();
        if (!file.exists()) {
            return true;
        }

        long modified = file.lastModified();
        if (this.apiKey == null || this.urchinApiKey == null || this.xadiaApiKey == null
                || modified != this.configLastLoaded) {
            JsonObject config;
            try {
                config = readConfig();
            } catch (IOException ex) {
                // Not marked as read, so the next caller tries again; the keys in use stay
                logReadFailure(ex);
                return false;
            } catch (UnreadableConfigException ex) {
                /*
                 * A typo, or an editor half way through saving: the keys in use stay, rather than
                 * all three turning empty and the next save writing that over the file for good.
                 * Only before the first read is there nothing in use - then whatever can be found.
                 */
                keepUnreadable(ex);
                JsonObject salvaged = salvageKeys(ex.text);
                if (this.apiKey == null) this.apiKey = getString(salvaged, APIKEY);
                if (this.urchinApiKey == null) this.urchinApiKey = getString(salvaged, URCHIN_API_KEY);
                if (this.xadiaApiKey == null) this.xadiaApiKey = getString(salvaged, XADIA_API_KEY);
                this.configLastLoaded = modified;
                return true;
            }
            this.readFailureLogged = false;
            String freshKey = currentKey(config, APIKEY, this.apiKey);
            String freshUrchinKey = currentKey(config, URCHIN_API_KEY, this.urchinApiKey);
            String freshXadiaKey = currentKey(config, XADIA_API_KEY, this.xadiaApiKey);
            boolean keyEdited = isEdited(this.apiKey, freshKey);
            boolean urchinEdited = isEdited(this.urchinApiKey, freshUrchinKey);
            boolean xadiaEdited = isEdited(this.xadiaApiKey, freshXadiaKey);
            this.apiKey = freshKey;
            this.urchinApiKey = freshUrchinKey;
            this.xadiaApiKey = freshXadiaKey;
            this.configLastLoaded = modified;
            this.onDisk = config;

            // What a source said under the old key is not what it says under this one
            if (urchinEdited) BlacklistTags.forget(TagSource.URCHIN);
            if (xadiaEdited) BlacklistTags.forget(TagSource.XADIA);
            // The key of a source that is off changes nothing on screen
            if ((keyEdited && this.statsSource == StatsSource.HYPIXEL)
                    || (urchinEdited && isTagSourceEnabled(TagSource.URCHIN))
                    || (xadiaEdited && isTagSourceEnabled(TagSource.XADIA))) {
                onApiKeyChanged();
            }
        }
        return true;
    }

    /** A key as config.json has it, or the one in use when that was set in the menu and not saved yet. */
    private String currentKey(JsonObject config, ModConfigNames name, String current) {
        return this.unsavedKeys.contains(name) ? current : getString(config, name);
    }

    /**
     * What to write to config.json: each setting changed here since the last save, and for every
     * other what the file says. So neither a hand edit nor a second game running at the same time is
     * undone by a save that is about something else.
     */
    private JsonObject merged(JsonObject current) {
        JsonObject merged = merge(this.lastInUse, current, this.onDisk);
        for (ModConfigNames group : new ModConfigNames[]{STAT_COLUMNS, TAB_SORT, SHOUT, AUTO_REQUEUE, NICKS}) {
            String name = group.toString();
            merged.add(name, merge(getJsonObject(this.lastInUse, group), current.getAsJsonObject(name),
                    getJsonObject(this.onDisk, group)));
        }
        // These are taken over from the file as soon as they are edited, so the ones in use are right
        for (ModConfigNames key : KEYS) {
            merged.add(key.toString(), current.get(key.toString()));
        }
        return merged;
    }

    private static JsonObject merge(JsonObject before, JsonObject current, JsonObject stored) {
        JsonObject merged = new JsonObject();
        for (Map.Entry<String, JsonElement> entry : current.entrySet()) {
            String name = entry.getKey();
            boolean changed = before == null || !entry.getValue().equals(before.get(name));
            JsonElement other = stored == null ? null : stored.get(name);
            merged.add(name, changed || other == null || other.isJsonNull() ? entry.getValue() : other);
        }
        if (stored != null) {
            // Unknown here, so from a later version. One known before was removed here, so stays out
            for (Map.Entry<String, JsonElement> entry : stored.entrySet()) {
                if (!has(current, entry.getKey()) && !has(before, entry.getKey())) {
                    merged.add(entry.getKey(), entry.getValue());
                }
            }
        }
        return merged;
    }

    /** Whatever the case: a gamemode written by hand may be in lower case. */
    private static boolean has(JsonObject object, String name) {
        return object != null && object.entrySet().stream().anyMatch(entry -> entry.getKey().equalsIgnoreCase(name));
    }

    /** Every setting as it is in use, in the shape of config.json. */
    private JsonObject inUse() {
        LinkedHashMap<String, Object> map = new LinkedHashMap<>();
        map.put(MOD_ENABLED.toString(), this.modEnabled);
        map.put(RENDER_HEADER_FOOTER.toString(), this.renderHeaderFooter);
        map.put(BED_ALERT.toString(), this.bedAlert);
        map.put(OBSIDIAN_ALERT.toString(), this.obsidianAlert);
        map.put(MENTION_STATS.toString(), this.mentionStats);
        map.put(NAME_COMPLETION.toString(), this.nameCompletion);
        map.put(AUTO_CLAIM.toString(), this.autoClaim);
        map.put(RANK.toString(), this.rank == null ? "" : this.rank.name());
        map.put(REWARD_RANKING.toString(), this.rewardRanking.toSerializable());
        map.put(NICKS.toString(), new TreeMap<>(this.nicks));
        map.put(RECORD.toString(), this.recording);
        map.put(STATS_SOURCE.toString(), this.statsSource.configValue());
        map.put(APIKEY.toString(), this.apiKey == null ? "" : this.apiKey); // Use the internal field, not getApiKey()
        map.put(URCHIN_API_KEY.toString(), this.urchinApiKey == null ? "" : this.urchinApiKey);
        map.put(XADIA_API_KEY.toString(), this.xadiaApiKey == null ? "" : this.xadiaApiKey);
        map.put(TAG_SOURCES.toString(), tagSourcesForConfig());
        map.put(XADIA_VERIFIED_ONLY.toString(), this.xadiaVerifiedOnly);
        map.put(STAT_COLUMNS.toString(), this.statColumns.toSerializable());
        map.put(TAB_SORT.toString(), this.statColumns.sortToSerializable());
        map.put(SHOUT.toString(), this.shoutSettings.toSerializable());
        map.put(AUTO_REQUEUE.toString(), this.requeueSettings.toSerializable());
        return Handler.getGson().toJsonTree(map).getAsJsonObject();
    }

    private void logReadFailure(IOException ex) {
        if (!this.readFailureLogged) {
            this.readFailureLogged = true;
            Log.warn("Could not open the config " + getFile() + " - trying again, and saving nothing until then", ex);
        }
    }

    /**
     * Whether a key as config.json has it now differs from the one in use, so was edited by hand.
     * The first read after start has nothing to differ from.
     */
    private boolean isEdited(String current, String fresh) {
        return current != null && !normalizeKey(fresh).equals(normalizeKey(current));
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
            writeAtomically(file, Handler.getGson().toJson(inUse()));
        } catch (Exception ex) {
            Log.warn("Could not create the config file " + file, ex);
        }
    }

    /** @return false when the file is there but could not be read; everything is then left as it was */
    private synchronized boolean loadConfigFromFile(int attempts) {
        if (!getFile().exists()) {
            makeFile();
        }
        // Before reading: an edit in between then counts as new
        long modified = getFile().lastModified();

        // One parse for every setting, instead of one per setting
        JsonObject config;
        boolean salvaged = false;
        try {
            config = readConfig(attempts);
        } catch (IOException ex) {
            logReadFailure(ex);
            return false;
        } catch (UnreadableConfigException ex) {
            /*
             * Everything else starts from its default, but a typo somewhere in the file is no
             * reason to lose the keys - those are the one thing that cannot just be set again.
             */
            keepUnreadable(ex);
            config = salvageKeys(ex.text);
            salvaged = true;
        }
        apiKey = currentKey(config, APIKEY, apiKey);
        urchinApiKey = currentKey(config, URCHIN_API_KEY, urchinApiKey);
        xadiaApiKey = currentKey(config, XADIA_API_KEY, xadiaApiKey);
        xadiaVerifiedOnly = getBoolean(config, XADIA_VERIFIED_ONLY, true);
        // The settings of an unreadable file are unknown, which is not the same as from before they existed
        loadTagSources(config, salvaged);
        renderHeaderFooter = getBoolean(config, RENDER_HEADER_FOOTER, true);
        modEnabled = getBoolean(config, MOD_ENABLED, true);
        bedAlert = getBoolean(config, BED_ALERT, false);
        obsidianAlert = getBoolean(config, OBSIDIAN_ALERT, false);
        mentionStats = getBoolean(config, MENTION_STATS, true);
        nameCompletion = getBoolean(config, NAME_COMPLETION, true);
        rank = HypixelRank.fromConfig(getString(config, RANK));
        setAutoClaimEnabled(getBoolean(config, AUTO_CLAIM, false));
        JsonElement ranking = config == null ? null : config.get(REWARD_RANKING.toString());
        rewardRanking.loadFrom(ranking != null && ranking.isJsonArray() ? ranking.getAsJsonArray() : null);
        loadNicks(getJsonObject(config, NICKS));
        recording = getBoolean(config, RECORD, false);
        StatsSource storedSource = StatsSource.fromConfig(getString(config, STATS_SOURCE));
        /*
         * A config from before there was a choice: whoever already had a key kept using Hypixel,
         * and keeps doing so. Everyone else starts on Bordic, which needs nothing set up.
         */
        statsSource = storedSource != null ? storedSource
                : (salvaged || apiKey == null || apiKey.trim().isEmpty() ? StatsSource.BORDIC : StatsSource.HYPIXEL);
        statColumns.loadFrom(getJsonObject(config, STAT_COLUMNS));
        statColumns.loadSortFrom(getJsonObject(config, TAB_SORT));
        shoutSettings.loadFrom(getJsonObject(config, SHOUT));
        requeueSettings.loadFrom(getJsonObject(config, AUTO_REQUEUE));
        configLastLoaded = modified;
        onDisk = salvaged ? null : config;
        lastInUse = inUse();
        // On in the file but off in use for want of a rank: the next save has to write that, or it is on once there is one
        lastInUse.addProperty(AUTO_CLAIM.toString(), getBoolean(config, AUTO_CLAIM, false));
        // The same for the switches of auto requeue: both off in the file is not how they are in use
        JsonObject storedRequeue = getJsonObject(config, AUTO_REQUEUE);
        for (String name : RequeueSettings.SWITCHES) {
            if (storedRequeue != null && storedRequeue.has(name)) {
                lastInUse.getAsJsonObject(AUTO_REQUEUE.toString()).add(name, storedRequeue.get(name));
            }
        }
        // A nick taken before this read is a change that is still to be saved
        JsonObject storedNicks = getJsonObject(config, NICKS);
        lastInUse.add(NICKS.toString(), storedNicks == null ? new JsonObject() : storedNicks);
        settingsRead = true;
        readFailureLogged = false;
        return true;
    }

    /**
     * A config from before the Blacklists screen has no list: Urchin was the only source then, and
     * on whenever its key was set - so it stays on for whoever had one.
     */
    private void loadTagSources(JsonObject config, boolean salvaged) {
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
            } else if (!salvaged && urchinApiKey != null && !urchinApiKey.trim().isEmpty()) {
                this.tagSources.add(TagSource.URCHIN);
            }
        }
    }

    /** A nick taken before the settings could be read is newer than the one in there. */
    private void loadNicks(JsonObject stored) {
        if (stored != null) {
            for (Map.Entry<String, JsonElement> entry : stored.entrySet()) {
                if (entry.getValue().isJsonPrimitive() && PlayerNames.isValid(entry.getValue().getAsString())) {
                    this.nicks.putIfAbsent(entry.getKey(), entry.getValue().getAsString());
                }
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

    public synchronized void init() {
        if (!loadConfigFromFile(START_READ_ATTEMPTS)) {
            scheduleRetry();
        }
    }

    private void scheduleRetry() {
        if (!this.retryScheduled) {
            this.retryScheduled = true;
            Handler.scheduleOnClientThread(this::retry, RETRY_MS);
        }
    }

    /** Catches up on a read or a save that failed. Client thread. */
    synchronized void retry() {
        this.retryScheduled = false;
        if (this.savePending) {
            save();
        } else if (!this.settingsRead && !readSettingsLate()) {
            scheduleRetry();
        }

        if (!this.retryScheduled) {
            this.failedRetries = 0;
            this.lockTold = false;
        } else if (!this.lockTold && ++this.failedRetries >= FAILED_RETRIES_BEFORE_TELLING) {
            // Nobody to tell in the main menu: the next retry tries again
            this.lockTold = tellPlayer(ChatColor.RED + "Can't save your settings: " + getFile().getName()
                    + " is locked. Changes are lost when you quit.");
        }
    }

    /** @return false when there is no player to tell. Replaced in the tests, which have no chat. */
    boolean tellPlayer(String message) {
        return OwnChat.tell(message);
    }

    /** The settings arrive after the start: what was loaded until then went by the defaults. */
    private boolean readSettingsLate() {
        if (!loadConfigFromFile(1)) {
            return false;
        }
        onApiKeyChanged();
        return true;
    }

    /**
     * Writes the settings changed since the last save to config.json, see {@link #merged}. While that
     * cannot be read nothing is written, since it may hold keys not known here. A save that could not be made is made up for once it can.
     */
    public synchronized void save() {
        if ((!this.settingsRead && !readSettingsLate()) || !reloadKeysFromDiskIfNeeded()) {
            this.savePending = true;
            scheduleRetry();
            return;
        }

        JsonObject current = inUse();
        JsonObject merged = merged(current);
        File file = getFile();
        try {
            writeAtomically(file, Handler.getGson().toJson(merged));
            onDisk = merged;
            lastInUse = current;
            configLastLoaded = file.lastModified();
            unsavedKeys.clear();
            savePending = false;
            writeFailureLogged = false;
        } catch (Exception ex) {
            // Worth a line in the log: an API key that is never written is gone after a restart
            if (!writeFailureLogged) {
                writeFailureLogged = true;
                Log.warn("Could not save the config to " + file + " - trying again", ex);
            }
            savePending = true;
            scheduleRetry();
        }
    }

    /** Tries again after a short pause when the file cannot be opened. */
    private JsonObject readConfig(int attempts) throws IOException, UnreadableConfigException {
        for (int attempt = 1; ; attempt++) {
            try {
                return readConfig();
            } catch (IOException ex) {
                if (attempt >= attempts) {
                    throw ex;
                }
                try {
                    Thread.sleep(START_READ_PAUSE_MS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                    throw ex;
                }
            }
        }
    }

    /**
     * The whole config file, or null when there is none.
     *
     * @throws IOException when there is one but it cannot be opened, which says nothing about what is in it
     * @throws UnreadableConfigException when there is one but it is not a JSON object - an empty
     *         file included, which is what an editor leaves behind half way through saving
     */
    private JsonObject readConfig() throws IOException, UnreadableConfigException {
        File file = getFile();
        if (!file.exists()) {
            return null;
        }

        String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);

        // Notepad and some other editors put a byte order mark in front, which is no JSON
        String json = text.startsWith("\uFEFF") ? text.substring(1) : text;
        JsonElement parsed;
        try {
            parsed = new JsonParser().parse(json);
        } catch (RuntimeException ex) {
            throw new UnreadableConfigException(text, ex);
        }

        if (parsed == null || !parsed.isJsonObject()) {
            throw new UnreadableConfigException(text, null);
        }
        return parsed.getAsJsonObject();
    }

    /** A config.json that is there but could not be read, with what it held. */
    private static final class UnreadableConfigException extends Exception {
        private final String text;

        private UnreadableConfigException(String text, Throwable cause) {
            super(cause);
            this.text = text == null ? "" : text;
        }
    }

    /**
     * Logs an unreadable config.json and keeps a copy of it as config.json.broken, since the next
     * save writes over it: whatever was set in it by hand can still be copied back from there. An
     * empty file holds nothing worth keeping.
     */
    private void keepUnreadable(UnreadableConfigException ex) {
        File file = getFile();
        Log.warn("Could not read the config from " + file + " - keeping the API keys in use", ex.getCause());
        if (ex.text.trim().isEmpty()) {
            return;
        }

        File copy = new File(file.getPath() + UNREADABLE_COPY_SUFFIX);
        try {
            writeAtomically(copy, ex.text);
            Log.warn("The unreadable config was copied to " + copy);
        } catch (IOException io) {
            Log.warn("Could not copy the unreadable config to " + copy, io);
        }
    }

    /**
     * The API keys of a config.json that is no valid JSON, picked out of its text one by one, so
     * that a missing comma elsewhere does not cost them. A key that cannot be found is left out.
     */
    static JsonObject salvageKeys(String text) {
        JsonObject keys = new JsonObject();
        for (ModConfigNames name : KEYS) {
            // The quote in front keeps "ApiKey" from matching the end of "UrchinApiKey"
            Matcher matcher = Pattern.compile("\"" + Pattern.quote(name.toString()) + "\"\\s*:\\s*\"([^\"\\\\]*)\"")
                    .matcher(text == null ? "" : text);
            if (matcher.find()) {
                keys.addProperty(name.toString(), matcher.group(1));
            }
        }
        return keys;
    }

    /**
     * Writes a file in full to a temporary file beside it, then moves that over it in one step. A
     * crash half way leaves the old file as it was - never an empty one, as writing straight into
     * the file did. The new file keeps the permissions of the old one; without an old one only the
     * user can read it, since it may hold keys.
     */
    public static void writeAtomically(File file, String content) throws IOException {
        Path target = file.toPath();
        Path temp = target.resolveSibling(target.getFileName() + ".tmp");
        Set<PosixFilePermission> permissions = permissionsFor(target);
        try {
            try (FileChannel channel = FileChannel.open(temp, StandardOpenOption.CREATE,
                    StandardOpenOption.TRUNCATE_EXISTING, StandardOpenOption.WRITE)) {
                if (permissions != null) {
                    Files.setPosixFilePermissions(temp, permissions);
                }
                ByteBuffer bytes = ByteBuffer.wrap(content.getBytes(StandardCharsets.UTF_8));
                while (bytes.hasRemaining()) {
                    channel.write(bytes);
                }
                // On the disk before the move, or a power cut could still leave an empty file behind
                channel.force(true);
            }

            try {
                Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            } catch (AtomicMoveNotSupportedException ex) {
                Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING);
            }
        } finally {
            Files.deleteIfExists(temp);
        }
    }

    /** Null where files have no such permissions, on Windows that is. */
    private static Set<PosixFilePermission> permissionsFor(Path file) throws IOException {
        if (Files.getFileAttributeView(file, PosixFileAttributeView.class) == null) {
            return null;
        }
        return Files.exists(file) ? Files.getPosixFilePermissions(file) : PosixFilePermissions.fromString("rw-------");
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
