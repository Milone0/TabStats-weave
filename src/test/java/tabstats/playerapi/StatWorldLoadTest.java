package tabstats.playerapi;

import tabstats.playerapi.api.MojangAPI;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.Test;
import tabstats.playerapi.api.BordicStatsAPI;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.ApiThrottleException;
import tabstats.playerapi.exception.BadJsonException;
import tabstats.playerapi.exception.NotCachedException;
import tabstats.playerapi.exception.PlayerCooldownException;
import tabstats.playerapi.exception.PlayerNullException;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Deque;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

/** Which players get loaded, and what becomes of a load for each answer an API can give. */
class StatWorldLoadTest {
    private static final UUID HANS = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID KLAUS = UUID.fromString("22222222-2222-4222-8222-222222222222");
    private static final UUID LOBBY_BOT = UUID.fromString("33333333-3333-2333-8333-333333333333");

    private interface Answer {
        JsonObject give() throws PlayerNullException, ApiRequestException, BadJsonException;
    }

    /** Answers from a list, and runs tasks only when told to. */
    private static final class FakeEnvironment implements LoadEnvironment {
        private final Deque<Answer> answers = new ArrayDeque<>();
        private final List<UUID> asked = new ArrayList<>();
        private final Deque<Runnable> tasks = new ArrayDeque<>();
        private final List<Long> delays = new ArrayList<>();
        private final List<String> namesAsked = new ArrayList<>();
        private final List<String> tagsAsked = new ArrayList<>();
        private final Deque<MojangAPI.Profile> profiles = new ArrayDeque<>();
        private boolean active = true;
        private boolean hypixelChosen;
        private HPlayer lookedUp;
        /** Ahead of the real clock, which players take their loading time from. */
        private long ahead;

        @Override
        public boolean isActive() {
            return this.active;
        }

        @Override
        public boolean isHypixelChosen() {
            return this.hypixelChosen;
        }

        @Override
        public HPlayer recentlyLookedUp(UUID uuid) {
            return this.lookedUp;
        }

        @Override
        public JsonObject fetch(UUID uuid) throws PlayerNullException, ApiRequestException, BadJsonException {
            this.asked.add(uuid);
            return this.answers.remove().give();
        }

        @Override
        public void lookUpTag(UUID uuid, String playerName) {
            this.tagsAsked.add(playerName);
        }

        @Override
        public MojangAPI.Profile lookUpName(String name) {
            this.namesAsked.add(name);
            return this.profiles.remove();
        }

        @Override
        public void schedule(Runnable task, long delayMs) {
            this.tasks.add(task);
            this.delays.add(delayMs);
        }

        @Override
        public long now() {
            return System.currentTimeMillis() + this.ahead;
        }

        private void runNext() {
            this.tasks.remove().run();
        }

        private void runAll() {
            while (!this.tasks.isEmpty()) {
                runNext();
            }
        }
    }

    private final FakeEnvironment environment = new FakeEnvironment();
    private final StatWorld world = new StatWorld(this.environment);

    private static JsonObject stats() {
        JsonObject player = new JsonObject();
        player.addProperty("displayname", "Hans");
        JsonObject whole = new JsonObject();
        whole.add("player", player);
        return whole;
    }

    private static JsonObject statsFromBordic() {
        JsonObject whole = stats();
        whole.addProperty(BordicStatsAPI.AS_OF, 1_000L);
        return whole;
    }

    private void answer(Answer answer) {
        this.environment.answers.add(answer);
    }

    private boolean ensureHans() {
        return this.world.ensureLoaded(HANS, "Hans", null);
    }

    /** Hans with stats from before the world that is on now. */
    private HPlayer outdatedHans() {
        HPlayer old = HPlayer.fromApi(HANS, "Hans", stats());
        this.world.addPlayer(HANS, old);
        this.environment.ahead = 60_000L;
        this.world.startNewWorld();
        return old;
    }

    // Who gets loaded

    @Test
    void anUnknownPlayerIsLoadedOnceHoweverOftenTheTickAsks() {
        answer(StatWorldLoadTest::stats);

        assertTrue(ensureHans());
        assertFalse(ensureHans(), "on the way");
        this.environment.runAll();
        assertFalse(ensureHans(), "there");

        assertEquals(Collections.singletonList(HANS), this.environment.asked);
        assertTrue(this.world.getPlayerByUUID(HANS).hasGameData());
        assertFalse(this.world.isLoading(HANS));
    }

    @Test
    void outdatedStatsAreLoadedAgainOncePerWorld() {
        HPlayer old = outdatedHans();
        answer(StatWorldLoadTest::stats);

        assertTrue(ensureHans());
        assertSame(old, this.world.getPlayerByUUID(HANS), "on screen meanwhile");
        this.environment.runAll();

        assertNotSame(old, this.world.getPlayerByUUID(HANS));
        // By this clock the new stats are outdated too, so only the once-per-world rule holds it back
        assertFalse(ensureHans());
        this.world.startNewWorld();
        assertTrue(ensureHans());
    }

    @Test
    void aNickIsNeverOutdated() {
        HPlayer nick = outdatedHans();
        nick.setNicked(true);

        assertFalse(ensureHans());
    }

    @Test
    void playersFromChatAreLoadedButNicksAreNot() {
        UUID nick = UUID.nameUUIDFromBytes(new byte[]{1});
        this.world.addRevealed("hans", new ChatRevealedPlayer(HANS, "Hans", true));
        this.world.addRevealed("klaus", new ChatRevealedPlayer(KLAUS, "Klaus", true));
        this.world.addRevealed("nick", new ChatRevealedPlayer(nick, "Nick", false));
        this.world.addPlayer(KLAUS, new HPlayer(KLAUS, "Klaus"));

        this.world.ensureChatRevealedLoaded();

        assertTrue(this.world.isLoading(HANS));
        assertFalse(this.world.isLoading(KLAUS), "has stats already");
        assertFalse(this.world.isLoading(nick));
    }

    @Test
    void outdatedStatsOfAPlayerFromChatAreLoadedAgain() {
        outdatedHans();
        this.world.revealFromChat("Hans");
        assertFalse(this.world.isLoading(HANS), "left to the tick");

        this.world.ensureChatRevealedLoaded();

        assertTrue(this.world.isLoading(HANS));
    }

    @Test
    void switchingBackOnLoadsAPlayerFromChatAgain() {
        this.world.addRevealed("hans", new ChatRevealedPlayer(HANS, "Hans", true));
        this.world.ensureChatRevealedLoaded();

        this.world.rerenderTabList();
        this.world.ensureChatRevealedLoaded();
        answer(StatWorldLoadTest::stats);
        this.environment.runAll();

        assertEquals(1, this.environment.asked.size(), "the dropped load asks nobody");
        assertNotNull(this.world.getPlayerByUUID(HANS));
    }

    @Test
    void anotherKeyOrSourceKeepsPlayersFromChatAndLoadsThemAgain() {
        UUID nick = UUID.nameUUIDFromBytes(new byte[]{1});
        this.world.addRevealed("hans", new ChatRevealedPlayer(HANS, "Hans", true));
        this.world.addRevealed("nick", new ChatRevealedPlayer(nick, "Nick", false));
        this.world.addPlayer(HANS, new HPlayer(HANS, "Hans"));

        this.world.recheckAllPlayers();
        this.world.ensureChatRevealedLoaded();

        assertEquals(2, this.world.getChatRevealedPlayers().size());
        assertTrue(this.world.isLoading(HANS));
        assertFalse(this.world.isLoading(nick));
    }

    @Test
    void aLoadWhoseTurnComesAfterSwitchingOffLetsGoOfThePlayer() {
        ensureHans();
        this.environment.active = false;
        this.environment.runAll();

        assertTrue(this.environment.asked.isEmpty());
        assertTrue(this.world.needsLoad(HANS));
    }

    // What becomes of a load

    @Test
    void aPlayerAChatCommandJustFetchedIsTakenOver() {
        this.environment.lookedUp = new HPlayer(HANS, "Hans");
        ensureHans();
        this.environment.runAll();

        assertSame(this.environment.lookedUp, this.world.getPlayerByUUID(HANS));
        assertTrue(this.environment.asked.isEmpty());
    }

    @Test
    void anOutdatedLookupIsOnlyShownUntilTheNewStatsAreIn() {
        this.environment.lookedUp = new HPlayer(HANS, "Hans");
        this.environment.ahead = 60_000L;
        this.world.startNewWorld();
        answer(() -> {
            assertSame(this.environment.lookedUp, this.world.getPlayerByUUID(HANS));
            return stats();
        });
        ensureHans();
        this.environment.runAll();

        assertNotSame(this.environment.lookedUp, this.world.getPlayerByUUID(HANS));
    }

    @Test
    void aThrottleIsWaitedOut() {
        answer(() -> {
            throw new ApiThrottleException(false, 20_000L);
        });
        answer(StatWorldLoadTest::stats);
        ensureHans();
        this.environment.runNext();

        long delay = this.environment.delays.get(1);
        assertTrue(delay >= 20_000L && delay < 20_500L, "spread a little: " + delay);
        assertTrue(this.world.isLoading(HANS));

        this.environment.runNext();
        assertTrue(this.world.getPlayerByUUID(HANS).hasGameData());
    }

    @Test
    void aCooldownIsWaitedOutToTheEnd() {
        answer(() -> {
            throw new PlayerCooldownException(42_000L);
        });
        ensureHans();
        this.environment.runNext();

        assertEquals(Arrays.asList(0L, 42_000L), this.environment.delays);
    }

    @Test
    void theTagIsAskedForOnceWhileTheStatsHaveToWait() {
        answer(() -> {
            throw new PlayerCooldownException(42_000L);
        });
        answer(() -> {
            throw new ApiThrottleException(false, 20_000L);
        });
        answer(() -> {
            throw new PlayerCooldownException(1_000L);
        });
        answer(StatWorldLoadTest::stats);
        ensureHans();
        this.environment.runNext();
        assertEquals(Arrays.asList("Hans"), this.environment.tagsAsked);

        this.environment.runAll();
        assertEquals(Arrays.asList("Hans"), this.environment.tagsAsked);
        assertTrue(this.world.getPlayerByUUID(HANS).hasGameData());
    }

    @Test
    void failuresAreRetriedWithGrowingPausesUntilItGivesUp() {
        for (int i = 0; i < 9; i++) {
            answer(() -> {
                throw new ApiRequestException("down");
            });
        }
        ensureHans();
        this.environment.runAll();

        assertEquals(Arrays.asList(0L, 0L, 250L, 500L, 1_000L, 2_000L, 4_000L, 8_000L, 16_000L), this.environment.delays);
        assertFalse(this.world.getPlayerByUUID(HANS).hasGameData());
        assertFalse(ensureHans(), "not asked for again in this world");
    }

    @Test
    void anAnswerOfAnUnexpectedShapeCountsAsAFailure() {
        answer(JsonObject::new);
        answer(StatWorldLoadTest::stats);
        ensureHans();
        this.environment.runAll();

        assertTrue(this.world.getPlayerByUUID(HANS).hasGameData());
    }

    @Test
    void aPlayerBordicDoesNotKnowIsNotAskedForAgain() {
        answer(() -> {
            throw new NotCachedException();
        });
        ensureHans();
        this.environment.runAll();

        assertEquals(1, this.environment.asked.size());
        assertFalse(this.world.getPlayerByUUID(HANS).hasGameData());
        assertFalse(ensureHans());
    }

    @Test
    void aFailedReloadKeepsTheOldStats() {
        HPlayer old = outdatedHans();
        answer(() -> {
            throw new NotCachedException();
        });
        ensureHans();
        this.environment.runAll();

        assertSame(old, this.world.getPlayerByUUID(HANS));
        assertFalse(ensureHans(), "not again in this world");
    }

    @Test
    void aLobbyBotIsAskedForOnceAndNotShown() {
        answer(() -> {
            throw new PlayerNullException();
        });
        this.world.ensureLoaded(LOBBY_BOT, "Bot", null);
        this.environment.runAll();

        assertNull(this.world.getPlayerByUUID(LOBBY_BOT));
        assertFalse(this.world.ensureLoaded(LOBBY_BOT, "Bot", null));
        assertEquals(1, this.world.getV2Lookups());
        assertEquals(0, this.world.getV2Hits());
    }

    @Test
    void aPlayerHypixelDoesNotKnowIsAskedForOnce() {
        answer(() -> {
            throw new PlayerNullException();
        });
        ensureHans();
        this.environment.runAll();

        assertEquals(1, this.environment.asked.size());
        assertFalse(this.world.getPlayerByUUID(HANS).hasGameData());
        assertFalse(ensureHans());
    }

    @Test
    void aNameFromChatWhoseAccountWasNeverOnHypixelIsANick() {
        this.environment.profiles.add(MojangAPI.Profile.found(HANS, "Hans"));
        this.world.revealFromChat("Hans");
        this.environment.runAll();
        answer(() -> {
            throw new PlayerNullException();
        });
        this.world.ensureChatRevealedLoaded();
        this.environment.runAll();

        ChatRevealedPlayer hans = this.world.getChatRevealedPlayers().get(0);
        assertEquals("Hans", hans.getName());
        assertFalse(hans.hasRealProfile());
        assertNull(this.world.getPlayerByUUID(HANS), "the account belongs to somebody else");

        this.world.ensureChatRevealedLoaded();
        assertTrue(this.environment.tasks.isEmpty());
    }

    @Test
    void bordicsAnswerIsDroppedWhenHypixelWasChosenMeanwhile() {
        answer(() -> {
            this.environment.hypixelChosen = true;
            this.world.rerenderTabList();
            return statsFromBordic();
        });
        answer(StatWorldLoadTest::stats);
        ensureHans();
        this.environment.runAll();

        assertEquals(2, this.environment.asked.size());
        assertFalse(this.world.getPlayerByUUID(HANS).isFromCache());
    }

    @Test
    void olderStatsOfTheCacheDoNotReplaceLiveOnes() {
        this.environment.hypixelChosen = true;
        HPlayer live = outdatedHans();
        answer(StatWorldLoadTest::statsFromBordic);
        answer(StatWorldLoadTest::stats);

        ensureHans();
        this.environment.runNext();
        assertSame(live, this.world.getPlayerByUUID(HANS));

        this.environment.runAll();
        assertEquals(2, this.environment.asked.size(), "Hypixel is tried again");
        assertNotSame(live, this.world.getPlayerByUUID(HANS));
    }

    @Test
    void olderStatsAChatCommandGotFromTheCacheDoNotReplaceLiveOnes() throws InterruptedException {
        this.environment.hypixelChosen = true;
        HPlayer live = HPlayer.fromApi(HANS, "Hans", stats());
        this.world.addPlayer(HANS, live);
        this.environment.ahead = 1L;
        this.world.startNewWorld();
        // The command is typed in the new world, so what it got is not outdated
        Thread.sleep(50L);
        this.environment.lookedUp = HPlayer.fromApi(HANS, "Hans", statsFromBordic());
        assertTrue(this.world.isOutdated(live));
        assertFalse(this.world.isOutdated(this.environment.lookedUp));
        answer(StatWorldLoadTest::statsFromBordic);
        answer(StatWorldLoadTest::stats);

        ensureHans();
        this.environment.runNext();
        assertSame(live, this.world.getPlayerByUUID(HANS));

        this.environment.runAll();
        assertEquals(2, this.environment.asked.size(), "Hypixel is tried again");
        assertNotSame(live, this.world.getPlayerByUUID(HANS));
        assertFalse(this.world.getPlayerByUUID(HANS).isFromCache());
    }

    @Test
    void withBordicChosenNewerLiveStatsStayForThisWorld() {
        HPlayer live = outdatedHans();
        answer(StatWorldLoadTest::statsFromBordic);

        ensureHans();
        this.environment.runAll();

        assertSame(live, this.world.getPlayerByUUID(HANS));
        assertFalse(ensureHans());
    }

    @Test
    void aRealPlayerIsLoadedThoughANickOfThatNameIsKnown() {
        UUID nickId = UUID.fromString("44444444-4444-1444-8444-444444444444");
        HPlayer nick = new HPlayer(nickId, "Hans");
        nick.setNicked(true);
        this.world.addPlayer(nickId, nick);
        answer(StatWorldLoadTest::stats);

        assertTrue(ensureHans());
        this.environment.runAll();

        assertEquals(Collections.singletonList(HANS), this.environment.asked);
        assertFalse(this.world.getPlayerByUUID(HANS).isNicked());
    }

    @Test
    void aPlayerWhoQuitsDuringTheNameLookupGetsNoRow() {
        this.environment.profiles.add(MojangAPI.Profile.NOT_FOUND);
        this.world.revealFromChat("Ghost");
        this.world.hideFromChat("Ghost");

        this.environment.tasks.remove().run();

        assertTrue(this.world.getChatRevealedPlayers().isEmpty());
    }

    @Test
    void whoeverComesBackDuringTheLookupIsShownAllTheSame() {
        this.environment.profiles.addAll(Arrays.asList(MojangAPI.Profile.FAILED, MojangAPI.Profile.NOT_FOUND));
        this.world.revealFromChat("Ghost");
        this.world.hideFromChat("Ghost");
        this.world.revealFromChat("Ghost");

        this.environment.tasks.remove().run();
        this.environment.tasks.remove().run();

        assertEquals(1, this.world.getChatRevealedPlayers().size());
    }

    @Test
    void aNameLookedUpForTheLobbyBeforeIsNotShownInTheNextOne() {
        this.environment.profiles.add(MojangAPI.Profile.NOT_FOUND);
        this.world.revealFromChat("Ghost");
        this.world.clearChatRevealed();

        this.environment.tasks.remove().run();

        assertTrue(this.world.getChatRevealedPlayers().isEmpty());
    }

    @Test
    void aPartyMemberIsLookedUpAgainAfterAFailure() {
        this.environment.profiles.addAll(Arrays.asList(MojangAPI.Profile.RATE_LIMITED, MojangAPI.Profile.FAILED,
                MojangAPI.Profile.NOT_FOUND));
        this.world.revealPartyMember("Shadow");
        for (int i = 0; i < 3; i++) {
            this.environment.tasks.remove().run();
        }

        assertEquals("Shadow", this.world.getChatRevealedPlayers().get(0).getName());
        assertTrue(this.environment.tasks.isEmpty());
        assertEquals(Arrays.asList(0L, StatWorld.PARTY_RETRY_MS, StatWorld.PARTY_RETRY_MS), this.environment.delays);
    }

    @Test
    void theRetriesEndWithTheLobbyAndAreNotForStrangers() {
        this.environment.profiles.addAll(Arrays.asList(MojangAPI.Profile.FAILED, MojangAPI.Profile.FAILED,
                MojangAPI.Profile.FAILED));
        this.world.revealFromChat("Hans");
        this.environment.tasks.remove().run();
        assertTrue(this.environment.tasks.isEmpty(), "their next message tries again");

        this.world.revealPartyMember("Shadow");
        this.environment.tasks.remove().run();
        this.world.clearChatRevealed();
        this.environment.tasks.remove().run();
        assertTrue(this.environment.tasks.isEmpty());
    }

    @Test
    void aPartyMemberWhoWroteSomethingFirstGetsTheRetriesToo() {
        this.environment.profiles.addAll(Arrays.asList(MojangAPI.Profile.FAILED, MojangAPI.Profile.NOT_FOUND));
        this.world.revealFromChat("Shadow");
        this.world.revealPartyMember("Shadow");
        this.environment.tasks.remove().run();
        this.environment.tasks.remove().run();

        assertEquals("Shadow", this.world.getChatRevealedPlayers().get(0).getName());
    }
}
