package tabstats.playerapi;

import tabstats.playerapi.PlayerLoads.Load;
import tabstats.playerapi.api.HypixelAPI;
import tabstats.playerapi.api.MojangAPI;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.ApiThrottleException;
import tabstats.playerapi.exception.BadJsonException;
import tabstats.playerapi.exception.NotCachedException;
import tabstats.playerapi.exception.PlayerCooldownException;
import tabstats.playerapi.exception.PlayerNullException;
import tabstats.util.ChatColor;
import tabstats.util.Log;
import tabstats.recorder.Recorder;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ThreadLocalRandom;
import java.util.concurrent.atomic.AtomicInteger;

public class StatWorld {
    /** Once more players than this are cached, the ones no longer around are dropped. */
    protected static final int MAX_CACHED_PLAYERS = 500;
    /** Failed attempts 0 to 8 - after that a player is shown without stats. A throttle is no failure. */
    private static final int MAX_API_RETRIES = 8;
    /** Spreads the retries that wait for the same throttle to lift, so they do not all fire at once. */
    private static final long THROTTLE_JITTER_MS = 500L;
    /** How long live stats stay on screen before Hypixel is tried again, while only older ones are to be had. */
    private static final long LIVE_RETRY_MS = 30_000L;
    /** Upper bound on chat reveals, so a busy lobby cannot grow the tab list without end. */
    private static final int MAX_CHAT_REVEALED = 80;
    /** Failed name lookups are skipped for 30 s, so this covers the wait for a full lobby. */
    static final int PARTY_RETRIES = 6;
    static final long PARTY_RETRY_MS = 15_000L;

    private final ConcurrentHashMap<UUID, HPlayer> worldPlayers = new ConcurrentHashMap<>();
    private final Map<String, HPlayer> nameAliases = new ConcurrentHashMap<>();
    final PlayerLoads loads = new PlayerLoads();
    /** Players known only from chat, keyed by lower-case name, in the order they were revealed. */
    private final Map<String, ChatRevealedPlayer> chatRevealed =
            Collections.synchronizedMap(new LinkedHashMap<String, ChatRevealedPlayer>());
    /**
     * The name lookups under way, keyed likewise. One that is no longer in here when its answer comes
     * was called off: the player quit, or the lobby was left. Changed under the lock of {@link #chatRevealed}.
     */
    private final Map<String, NameLookup> chatLookups = new ConcurrentHashMap<>();
    /**
     * When the current world was joined. A new world is a new game, and stats loaded before it
     * miss whatever has been played since - the winstreak above all.
     */
    private volatile long worldJoinedAt;
    /** When everyone was last rechecked; stats loaded before that are outdated as well. */
    private volatile long recheckedAt;
    /** Players already loaded again in this world, so a reload that fails is not retried every tick. */
    private final Set<UUID> refreshed = ConcurrentHashMap.newKeySet();
    /** How many version 2 UUIDs were looked up, and for how many of them Hypixel had a player. */
    private final AtomicInteger v2Lookups = new AtomicInteger();
    private final AtomicInteger v2Hits = new AtomicInteger();

    private final LoadEnvironment environment;

    public StatWorld() {
        this(LoadEnvironment.LIVE);
    }

    StatWorld(LoadEnvironment environment) {
        this.environment = environment;
        this.worldJoinedAt = environment.now();
    }

    public void removePlayer(UUID playerUUID) {
        removeAliases(worldPlayers.remove(playerUUID));
        loads.release(playerUUID);
    }

    public void addPlayer(UUID playerUUID, HPlayer player) {
        HPlayer previous = worldPlayers.put(playerUUID, player);
        registerAlias(player, player.getPlayerName());
        if (previous != player) {
            // The name in its team colour is another alias every game, and would keep the old stats in memory
            removeAliases(previous);
        }
    }

    /**
     * Called on every world change. Everything loaded so far stays on screen, but counts as
     * outdated from now on and is loaded again as the players show up.
     */
    public void startNewWorld() {
        this.worldJoinedAt = this.environment.now();
        this.refreshed.clear();
        this.loads.dropWaiting();
        // Names picked up from chat belong to the lobby just left
        clearChatRevealed();
    }

    /** Whether a player's stats were loaded before the current world or the last recheck. */
    public boolean isOutdated(HPlayer player) {
        return !player.isNicked() && player.getLoadedAt() < Math.max(this.worldJoinedAt, this.recheckedAt);
    }

    /**
     * Whether a player has to be loaded now: not cached and not on their way, or cached with outdated
     * stats, which is made up for once per world.
     */
    boolean needsLoad(UUID uuid) {
        if (this.loads.isClaimed(uuid)) {
            return false;
        }

        HPlayer known = getPlayerByUUID(uuid);
        return known == null || (isOutdated(known) && !this.refreshed.contains(uuid));
    }

    /**
     * Starts loading a player who {@link #needsLoad needs it}; old stats stay on screen until the new
     * ones are in. The only way a load starts. The tick calls it for everyone, so whoever is let go
     * of - by a new world, another key, the mod being switched back on - is picked up again by itself.
     * Client thread.
     *
     * @return whether a load was started
     */
    boolean ensureLoaded(UUID uuid, String playerName, String displayComponent) {
        if (!needsLoad(uuid) || !this.loads.claim(uuid)) {
            return false;
        }

        if (getPlayerByUUID(uuid) != null) {
            this.refreshed.add(uuid);
        }

        // None when the load of a player dropped from the cache is still running: that one is enough
        Load load = this.loads.open(uuid, playerName, displayComponent);
        if (load != null) {
            schedule(load, 0L);
        }
        return true;
    }

    /** {@link #ensureLoaded} for the players known only from chat, who have no entity. */
    void ensureChatRevealedLoaded() {
        for (ChatRevealedPlayer player : getChatRevealedPlayers()) {
            if (player.hasRealProfile()) {
                ensureLoaded(player.getUuid(), player.getName(), null);
            }
        }
    }

    /**
     * Re-render tab list: For each player check if they're in cache, if yes display cached data,
     * if not in cache then fetch stats for that player only
     */
    public void rerenderTabList() {
        // Clear tracking to allow fresh processing but preserve cached players. The actual
        // re-rendering happens in WorldLoader.onClientTick: cached players display immediately,
        // everyone else is fetched. Requests that are out already are left to finish;
        // a reload still waiting for its turn is dropped, so its player has to be allowed another.
        refreshed.clear();
        loads.releaseIdle();
    }

    /**
     * Recheck all players: loads everyone again regardless of cache status, e.g. because a key or
     * a source changed. A request that is out already is not sent a second time, and a player
     * Hypixel would refuse right now keeps the old stats on screen until it hands them out again.
     * Players known only from chat stay revealed: they are still in the lobby, and a nicked party
     * member is not announced a second time.
     */
    public void recheckAllPlayers() {
        this.recheckedAt = this.environment.now();
        for (Map.Entry<UUID, HPlayer> entry : this.worldPlayers.entrySet()) {
            if (!entry.getValue().hasGameData() || HypixelAPI.playerCooldownLeft(entry.getKey()) == 0L) {
                this.worldPlayers.remove(entry.getKey(), entry.getValue());
            }
        }
        this.nameAliases.values().retainAll(new HashSet<>(this.worldPlayers.values()));
        this.refreshed.clear();
        PlayerLookup.clearCache();
        // Last, so nobody released here is still taken for up to date
        this.loads.releaseIdle();
    }

    public ConcurrentHashMap<UUID, HPlayer> getWorldPlayers() {
        return this.worldPlayers;
    }

    /** Whether a load for this player has been started and not finished, for {@code /tabstats where}. */
    public boolean isLoading(UUID uuid) { return this.loads.isClaimed(uuid); }

    public HPlayer getPlayerByUUID(UUID uuid) {
        return this.worldPlayers.get(uuid);
    }

    /**
     * A cached player by UUID, or else by a name - but only when that can be the same player: a nick
     * may well be the name of a real account, which is somebody else.
     */
    public HPlayer getPlayerByIdentity(UUID uuid, String... fallbackName) {
        HPlayer player = this.worldPlayers.get(uuid);
        if (player != null) {
            return player;
        }

        if (fallbackName != null) {
            for (String candidate : fallbackName) {
                HPlayer aliased = getPlayerByName(candidate);
                if (aliased != null && canBeSame(uuid, aliased)) {
                    return aliased;
                }
            }
        }

        return null;
    }

    /**
     * Whether a player known under another UUID can be the one asked for. A version 2 UUID can stand
     * for anybody. A real account (version 4) has only the one UUID, and any other is a nick's.
     */
    private static boolean canBeSame(UUID uuid, HPlayer known) {
        if (uuid.version() == 2 || known.getUuid().version() == 2) {
            return true;
        }
        return uuid.version() != 4 && known.isNicked();
    }

    /** A cached player by any name they were seen under, ignoring case. */
    public HPlayer getPlayerByName(String name) {
        if (name == null) {
            return null;
        }

        String normalized = name.trim();
        return normalized.isEmpty() ? null : this.nameAliases.get(normalized.toLowerCase(Locale.ROOT));
    }

    /** How many version 2 UUIDs were looked up this session, for {@code /tabstats where}. */
    public int getV2Lookups() {
        return this.v2Lookups.get();
    }

    /** How many of those Hypixel actually had a player for. */
    public int getV2Hits() {
        return this.v2Hits.get();
    }

    /**
     * Runs a load in the background after {@code delayMs}. The wait happens on the scheduler, so a
     * retry that is waiting out a throttle never ties up a thread.
     */
    private void schedule(Load load, long delayMs) {
        this.environment.scheduleFetch(() -> run(load), delayMs);
    }

    void run(Load load) {
        if (!this.loads.begin(load)) {
            return;
        }

        try {
            loadStats(load);
        } catch (RuntimeException | Error ex) {
            // Nothing else ends the load then, and the player would show as loading for good
            giveUp(load);
            throw ex;
        }
    }

    void loadStats(Load load) {
        UUID uuid = load.uuid;
        String playerName = load.playerName;
        String displayComponent = load.displayComponent;
        if (!this.environment.isActive()) {
            this.loads.finish(load);
            return;
        }

        HPlayer existing = getPlayerByIdentity(uuid, displayComponent, playerName);
        if (existing != null && !isOutdated(existing)) {
            cachePlayer(load, existing, displayComponent);
            return;
        }

        /* Just fetched for a chat command - Hypixel would refuse to hand the same player out again this soon. */
        HPlayer lookedUp = this.environment.recentlyLookedUp(uuid);
        if (lookedUp != null && !isOlderThanShown(lookedUp)) {
            if (!isOutdated(lookedUp)) {
                cachePlayer(load, lookedUp, playerName, displayComponent);
                return;
            }

            if (existing == null) {
                // From before this game, but better than nothing while the new stats load
                this.addPlayer(uuid, lookedUp);
            }
        }

        boolean versionTwo = uuid.version() == 2;
        if (versionTwo && !load.countedAsV2) {
            load.countedAsV2 = true;
            this.v2Lookups.incrementAndGet();
        }

        try {
            JsonObject wholeObject = this.environment.fetch(uuid);
            // Only real players have API data, so whoever comes back here is not nicked
            HPlayer hPlayer = HPlayer.fromApi(uuid, playerName, wholeObject);
            if (load.isInterrupted() && hPlayer.isFromCache() && this.environment.isHypixelChosen()) {
                // Hypixel was chosen while Bordic was still answering
                retryLater(load, 0L);
                return;
            }
            if (versionTwo) {
                this.v2Hits.incrementAndGet();
            }
            if (isOlderThanShown(hPlayer)) {
                recordLoad(load, "older than shown", hPlayer.getCachedAt());
                if (this.environment.isHypixelChosen()) {
                    waitOut(load, LIVE_RETRY_MS);
                } else {
                    giveUp(load);
                }
                return;
            }
            cachePlayer(load, hPlayer, playerName, displayComponent);
        } catch (ApiThrottleException ex) {
            // Requests are paused for everyone; come back once the pause is over
            askForTag(load);
            long jitter = ThreadLocalRandom.current().nextLong(THROTTLE_JITTER_MS);
            waitOut(load, ex.getRetryAfterMs() + jitter);
        } catch (PlayerCooldownException ex) {
            // Only this player has to wait; everyone else is still asked for right away
            Log.info(playerName + " was asked for too recently for Hypixel - retrying in "
                    + (ex.getRetryAfterMs() / 1000L) + "s");
            askForTag(load);
            waitOut(load, ex.getRetryAfterMs());
        } catch (NotCachedException ex) {
            if (load.isInterrupted()) {
                // Perhaps no longer the source that is asked
                retryLater(load, 0L);
            } else if (versionTwo) {
                this.loads.settle(load);
            } else {
                // The cache's answer would not change a moment later; retrying only adds load
                giveUp(load);
            }
        } catch (PlayerNullException ex) {
            // Hypixel's own answer that there is no such player, which stays the same however often it is asked
            if (load.isInterrupted()) {
                retryLater(load, 0L);
            } else if (versionTwo) {
                // Version 2 UUIDs with no API data are NPCs and lobby bots - the claim stays so we don't re-fetch
                this.loads.settle(load);
            } else if (unmaskNick(uuid)) {
                this.loads.finish(load);
            } else {
                giveUp(load);
            }
        } catch (ApiRequestException | BadJsonException ex) {
            retryLater(load, backoff(load.attempt));
        } catch (RuntimeException ex) {
            // A player object shaped differently than expected - treat it like a failed call
            Log.warn("Unexpected API answer for " + playerName, ex);
            retryLater(load, backoff(load.attempt));
        }
    }

    /** Asks ahead of the stats: those can take minutes, which a warning about a tagged player must not wait for. */
    private void askForTag(Load load) {
        if (!load.tagAsked) {
            load.tagAsked = true;
            recordLoad(load, "tag asked ahead", 0L);
            this.environment.lookUpTag(load.uuid, load.playerName);
        }
    }

    /** Whether a cached answer is from before the live stats on screen, which it would only make worse. */
    private boolean isOlderThanShown(HPlayer answer) {
        HPlayer shown = getPlayerByUUID(answer.getUuid());
        return answer.isFromCache() && shown != null && shown.hasGameData() && !shown.isFromCache()
                && answer.getCachedAt() < shown.getLoadedAt();
    }

    /** Tries again after a failure, up to {@link #MAX_API_RETRIES} times. */
    void retryLater(Load load, long delayMs) {
        if (load.attempt >= MAX_API_RETRIES && !load.isInterrupted()) {
            Log.warn("Giving up on the stats of " + load.playerName + " after " + (load.attempt + 1) + " attempts");
            giveUp(load);
            return;
        }

        resume(load, delayMs, load.attempt + 1);
    }

    /**
     * Tries again once the pause an API asked for is over. That is no failed attempt, so it can go
     * on for as long as the world lasts: {@link #startNewWorld} drops the loads still waiting.
     */
    void waitOut(Load load, long delayMs) {
        resume(load, delayMs, load.attempt);
    }

    private static void recordLoad(Load load, String result, long number) {
        Recorder.write("load", "name", load.playerName, "uuid", load.uuid, "is", result, "cachedAt", number == 0L ? null : number);
    }

    private void resume(Load load, long delayMs, int nextAttempt) {
        Recorder.write("load", "name", load.playerName, "uuid", load.uuid, "is", "again", "in", delayMs, "attempt", nextAttempt);
        if (this.loads.pause(load)) {
            // The source or a key changed meanwhile, so whatever there was to wait for may be gone
            load.attempt = 0;
            schedule(load, 0L);
            return;
        }

        load.attempt = nextAttempt;
        schedule(load, delayMs);
    }

    /** Shows the player without stats rather than not at all, and stops asking for them in this world. */
    private void giveUp(Load load) {
        HPlayer existing = getPlayerByUUID(load.uuid);
        if (existing != null && existing.hasGameData()) {
            // A failed reload: the stats from an earlier game stay, and are not asked for again in this world
            this.refreshed.add(load.uuid);
            this.loads.finish(load);
            return;
        }

        cachePlayer(load, HPlayer.withoutStats(load.uuid, load.playerName), load.playerName, load.displayComponent);
    }

    /** Exponential backoff for failed calls: 0, 250, 500, 1000 ... 16000 ms. */
    private static long backoff(int attempt) {
        return attempt == 0 ? 0L : 250L << (attempt - 1);
    }

    /**
     * A name showed up in chat. Resolves it to a UUID, so the player can be drawn in the tab list
     * even though a pre-game lobby gives them no tab entry of their own. The tick then loads the
     * stats, see {@link #ensureChatRevealedLoaded}. A name that could not be looked up is tried
     * again with the player's next message.
     */
    public void revealFromChat(String name) {
        reveal(name, 0);
    }

    /**
     * The same for a member of the player's own party. Their join line comes only once, so a failed
     * lookup is repeated for as long as they are in this lobby, up to {@value #PARTY_RETRIES} times.
     */
    void revealPartyMember(String name) {
        reveal(name, PARTY_RETRIES);
    }

    private void reveal(String name, int retries) {
        if (name == null || !this.environment.isActive()) {
            return;
        }

        String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        String key = trimmed.toLowerCase(Locale.ROOT);
        NameLookup lookup = new NameLookup(retries);
        synchronized (this.chatRevealed) {
            if (this.chatRevealed.containsKey(key) || this.chatRevealed.size() >= MAX_CHAT_REVEALED) {
                return;
            }

            /* Already fetched for some other reason - they have an entity, or they chatted before. */
            HPlayer known = getPlayerByName(trimmed);
            if (known != null) {
                addRevealed(key, new ChatRevealedPlayer(known.getUuid(), known.getPlayerName(), !known.isNicked()));
                return;
            }

            NameLookup running = this.chatLookups.putIfAbsent(key, lookup);
            if (running != null) {
                // A party member who also wrote something is still worth the retries
                running.retries = Math.max(running.retries, retries);
                return;
            }
        }

        this.environment.schedule(() -> lookUpRevealed(trimmed, key, lookup), 0L);
    }

    private void lookUpRevealed(String name, String key, NameLookup lookup) {
        MojangAPI.Profile profile = MojangAPI.Profile.FAILED;
        try {
            profile = this.environment.lookUpName(name);
        } finally {
            Recorder.write("reveal", "name", name, "is", profile.failed() ? "lookup failed" : profile.exists() ? "account" : "no account");
            if (!profile.failed()) {
                finishReveal(key, lookup, revealed(name, key, profile));
            } else if (retryLater(key, lookup)) {
                this.environment.schedule(() -> lookUpRevealed(name, key, lookup), PARTY_RETRY_MS);
            }
        }
    }

    /** Uses up one retry of a failed lookup. Without any left, or when nobody waits for it any more, it ends. */
    private boolean retryLater(String key, NameLookup lookup) {
        synchronized (this.chatRevealed) {
            if (lookup.retries <= 0) {
                this.chatLookups.remove(key, lookup);
                return false;
            }
            lookup.retries--;
            return this.chatLookups.get(key) == lookup;
        }
    }

    /** A name from the chat being looked up. */
    private static final class NameLookup {
        /** How often it is repeated when it fails. Guarded by {@link #chatRevealed}. */
        private int retries;

        private NameLookup(int retries) {
            this.retries = retries;
        }
    }

    private static ChatRevealedPlayer revealed(String name, String key, MojangAPI.Profile profile) {
        if (profile.exists()) {
            return new ChatRevealedPlayer(profile.getUuid(), profile.getName(), true);
        }

        // No Mojang account behind the name: on Hypixel that means a nick
        return nick(name, key);
    }

    /**
     * Kept out of the player cache on purpose - the placeholder UUID is not a real identity, and an
     * alias under it would label the real tab entry of that name too.
     */
    private static ChatRevealedPlayer nick(String name, String key) {
        UUID placeholder = UUID.nameUUIDFromBytes(("TabStatsNick:" + key).getBytes(StandardCharsets.UTF_8));
        return new ChatRevealedPlayer(placeholder, name, false);
    }

    /**
     * Turns a chat reveal into a nick, once Hypixel says that the account of that name was never on it:
     * whoever wears the name in this lobby is somebody else.
     *
     * @return false when the player was not revealed by chat
     */
    private boolean unmaskNick(UUID uuid) {
        synchronized (this.chatRevealed) {
            for (Map.Entry<String, ChatRevealedPlayer> entry : this.chatRevealed.entrySet()) {
                if (uuid.equals(entry.getValue().getUuid())) {
                    Recorder.write("reveal", "name", entry.getValue().getName(), "is", "never on Hypixel");
                    entry.setValue(nick(entry.getValue().getName(), entry.getKey()));
                    return true;
                }
            }
            return false;
        }
    }

    /**
     * Ends a lookup, and adds its player unless they, or this client, have left the lobby meanwhile.
     */
    private void finishReveal(String key, NameLookup lookup, ChatRevealedPlayer player) {
        synchronized (this.chatRevealed) {
            if (this.chatLookups.remove(key, lookup)) {
                addRevealed(key, player);
            }
        }
    }

    void addRevealed(String key, ChatRevealedPlayer player) {
        this.chatRevealed.put(key, player);
        Recorder.write("reveal", "name", player.getName(), "uuid", player.getUuid(), "is", player.hasRealProfile() ? "shown" : "nick");
    }

    /** Drops a chat reveal again, for when the server announces that the player left. */
    public void hideFromChat(String name) {
        if (name == null) {
            return;
        }

        String key = name.trim().toLowerCase(Locale.ROOT);
        synchronized (this.chatRevealed) {
            if (this.chatRevealed.remove(key) != null) {
                Recorder.write("reveal", "name", name, "is", "gone");
            }
            this.chatLookups.remove(key);
        }
    }

    public List<ChatRevealedPlayer> getChatRevealedPlayers() {
        synchronized (this.chatRevealed) {
            return new ArrayList<>(this.chatRevealed.values());
        }
    }

    public void clearChatRevealed() {
        synchronized (this.chatRevealed) {
            this.chatRevealed.clear();
            this.chatLookups.clear();
        }
    }

    /** Drops every cached player that is not in {@code keep} and not revealed by chat either. */
    protected void retainPlayers(Set<UUID> keep) {
        Set<UUID> safe = new HashSet<>(keep);
        // Chat-revealed players have no entity, so keep them out of the eviction
        for (ChatRevealedPlayer player : getChatRevealedPlayers()) {
            safe.add(player.getUuid());
        }

        for (UUID playerUUID : new ArrayList<>(this.worldPlayers.keySet())) {
            if (!safe.contains(playerUUID)) {
                removePlayer(playerUUID);
            }
        }
    }

    private void registerAlias(HPlayer player, String name) {
        if (player == null || name == null) {
            return;
        }

        String normalized = name.trim();
        if (normalized.isEmpty()) {
            return;
        }

        storeAlias(normalized, player);

        String stripped = ChatColor.stripColor(normalized);
        if (stripped != null && !stripped.equalsIgnoreCase(normalized)) {
            storeAlias(stripped, player);
        }
    }

    private void removeAliases(HPlayer player) {
        if (player == null) {
            return;
        }

        nameAliases.entrySet().removeIf(entry -> entry.getValue() == player);
    }

    private void storeAlias(String name, HPlayer player) {
        String trimmed = name.trim();
        if (trimmed.isEmpty()) {
            return;
        }

        nameAliases.put(trimmed.toLowerCase(Locale.ROOT), player);
    }

    /**
     * Caches a finished player and lets the tick pick up the next one. The aliases are only
     * registered here, so a name never points at a player that is still being fetched.
     */
    private void cachePlayer(Load load, HPlayer player, String... aliases) {
        recordLoad(load, player.hasGameData() ? "stats" : "no stats", player.isFromCache() ? player.getCachedAt() : 0L);
        this.addPlayer(load.uuid, player);
        for (String alias : aliases) {
            registerAlias(player, alias);
        }
        this.loads.finish(load);
    }
}
