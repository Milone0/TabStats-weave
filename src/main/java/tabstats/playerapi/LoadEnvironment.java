package tabstats.playerapi;

import com.google.gson.JsonObject;
import tabstats.TabStats;
import tabstats.config.ModConfig;
import tabstats.config.StatsSource;
import tabstats.playerapi.api.HypixelAPI;
import tabstats.playerapi.api.MojangAPI;
import tabstats.playerapi.api.TagCell;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.BadJsonException;
import tabstats.playerapi.exception.PlayerNullException;
import tabstats.util.Handler;

import java.util.UUID;

/** What {@link StatWorld} needs from the rest of the mod to load a player, so a test can stand in for it. */
interface LoadEnvironment {
    /** Whether the mod does anything right now, see {@link TabStats#isActive}. */
    boolean isActive();

    /** Whether stats are to come from Hypixel rather than from Bordic. */
    boolean isHypixelChosen();

    /** A player a chat command fetched a moment ago, or null. */
    HPlayer recentlyLookedUp(UUID uuid);

    /** Asks the stats source about a player. Blocks. */
    JsonObject fetch(UUID uuid) throws PlayerNullException, ApiRequestException, BadJsonException;

    /** Asks the blacklists that are on about a player, for the warning in the chat. Does not wait for them. */
    void lookUpTag(UUID uuid, String playerName);

    /** Asks for the account behind a name. Blocks. */
    MojangAPI.Profile lookUpName(String name);

    /** Runs a task off the client thread after {@code delayMs}. */
    void schedule(Runnable task, long delayMs);

    /** The same for one that {@link #fetch fetches} a player. */
    default void scheduleFetch(Runnable task, long delayMs) {
        schedule(task, delayMs);
    }

    long now();

    /** The real thing. */
    LoadEnvironment LIVE = new LoadEnvironment() {
        @Override
        public boolean isActive() {
            return TabStats.isActive();
        }

        @Override
        public boolean isHypixelChosen() {
            return ModConfig.getInstance().getStatsSource() == StatsSource.HYPIXEL;
        }

        @Override
        public HPlayer recentlyLookedUp(UUID uuid) {
            return PlayerLookup.getRecentByUuid(uuid);
        }

        @Override
        public JsonObject fetch(UUID uuid) throws PlayerNullException, ApiRequestException, BadJsonException {
            return new HypixelAPI().getWholeObject(uuid);
        }

        @Override
        public void lookUpTag(UUID uuid, String playerName) {
            TagCell.lookUp(uuid, playerName);
        }

        @Override
        public MojangAPI.Profile lookUpName(String name) {
            return new MojangAPI().lookupProfile(name);
        }

        @Override
        public void schedule(Runnable task, long delayMs) {
            Handler.schedule(task, delayMs);
        }

        @Override
        public void scheduleFetch(Runnable task, long delayMs) {
            // Any lookup may end up waiting for a batch at Bordic; HypixelAPI itself limits its requests
            Handler.scheduleWaiting(task, delayMs);
        }

        @Override
        public long now() {
            return System.currentTimeMillis();
        }
    };
}
