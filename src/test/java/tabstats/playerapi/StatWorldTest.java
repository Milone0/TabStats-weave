package tabstats.playerapi;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class StatWorldTest {
    private static final UUID HANS = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID KLAUS = UUID.fromString("22222222-2222-4222-8222-222222222222");

    /** Far enough off that a scheduled retry does not run during a test. */
    private static final long NEVER = 3_600_000L;

    private final StatWorld world = new StatWorld();

    @Test
    void aReloadedPlayerLeavesNoAliasOfTheOldStatsBehind() {
        // Known by an extra name, as by the display name of an earlier game
        HPlayer old = new HPlayer(HANS, "OldHans");
        HPlayer fresh = new HPlayer(HANS, "Hans");
        this.world.addPlayer(HANS, old);
        this.world.addPlayer(HANS, fresh);

        assertNull(this.world.getPlayerByName("OldHans"));
        assertSame(fresh, this.world.getPlayerByName("Hans"));
    }

    @Test
    void aReloadUnderTheSameNameKeepsTheName() {
        HPlayer fresh = new HPlayer(HANS, "Hans");
        this.world.addPlayer(HANS, new HPlayer(HANS, "Hans"));
        this.world.addPlayer(HANS, fresh);

        assertSame(fresh, this.world.getPlayerByName("hans"));
    }

    @Test
    void addingTheSamePlayerAgainKeepsTheirAlias() {
        HPlayer hans = new HPlayer(HANS, "Hans");
        this.world.addPlayer(HANS, hans);
        this.world.addPlayer(HANS, hans);

        assertSame(hans, this.world.getPlayerByName("Hans"));
    }

    private PlayerLoads.Load runningLoad() {
        assertTrue(this.world.loads.claim(HANS));
        PlayerLoads.Load load = this.world.loads.open(HANS, "Hans", null);
        assertTrue(this.world.loads.begin(load));
        return load;
    }

    @Test
    void waitingForAThrottleNeverGivesUp() {
        PlayerLoads.Load load = runningLoad();
        for (int i = 0; i < 20; i++) {
            this.world.waitOut(load, NEVER);
            assertTrue(this.world.loads.begin(load));
        }

        assertEquals(0, load.attempt);
        assertTrue(this.world.isLoading(HANS));
        assertNull(this.world.getPlayerByUUID(HANS));
    }

    @Test
    void failuresStillGiveUpWithWaitsInBetween() {
        PlayerLoads.Load load = runningLoad();
        for (int i = 0; i < 8; i++) {
            this.world.retryLater(load, NEVER);
            assertTrue(this.world.loads.begin(load));
            this.world.waitOut(load, NEVER);
            assertTrue(this.world.loads.begin(load));
        }
        assertTrue(this.world.isLoading(HANS));

        this.world.retryLater(load, NEVER);

        assertFalse(this.world.isLoading(HANS));
        assertFalse(this.world.getPlayerByUUID(HANS).hasGameData());
    }

    @Test
    void aNewWorldDropsALoadThatIsWaiting() {
        PlayerLoads.Load load = runningLoad();
        this.world.waitOut(load, NEVER);

        this.world.startNewWorld();

        assertFalse(this.world.isLoading(HANS));
        assertFalse(this.world.loads.begin(load), "its turn comes too late");
    }

    @Test
    void aNewWorldKeepsARequestThatIsOutAndTheClaimsOfNpcs() {
        PlayerLoads.Load load = runningLoad();
        assertTrue(this.world.loads.claim(KLAUS));

        this.world.startNewWorld();

        assertTrue(this.world.isLoading(HANS));
        assertFalse(load.isInterrupted());
        assertTrue(this.world.isLoading(KLAUS));
    }

    /** A world in which every load ends in an Error. */
    private static StatWorld failingWorld() {
        return new StatWorld() {
            @Override
            void loadStats(PlayerLoads.Load load) {
                throw new StackOverflowError();
            }
        };
    }

    @Test
    void anErrorEndsTheLoad() {
        StatWorld failing = failingWorld();
        assertTrue(failing.loads.claim(HANS));
        PlayerLoads.Load load = failing.loads.open(HANS, "Hans", null);

        assertThrows(StackOverflowError.class, () -> failing.run(load), "still reaches the log");

        assertFalse(failing.isLoading(HANS));
        assertFalse(failing.getPlayerByUUID(HANS).hasGameData());
    }

    @Test
    void anErrorInAReloadKeepsTheOldStats() {
        StatWorld failing = failingWorld();
        HPlayer old = new HPlayer(HANS, "Hans");
        failing.addPlayer(HANS, old);
        assertTrue(failing.loads.claim(HANS));
        PlayerLoads.Load load = failing.loads.open(HANS, "Hans", null);

        assertThrows(StackOverflowError.class, () -> failing.run(load));

        assertFalse(failing.isLoading(HANS));
        assertSame(old, failing.getPlayerByUUID(HANS));
    }

    @Test
    void switchingBackOnLoadsPlayersFromChatAgain() throws InterruptedException {
        BlockingQueue<UUID> asked = new LinkedBlockingQueue<>();
        StatWorld recording = new StatWorld() {
            @Override
            void loadStats(PlayerLoads.Load load) {
                asked.add(load.uuid);
            }
        };
        UUID nick = UUID.nameUUIDFromBytes(new byte[]{1});
        recording.revealIfStillCurrent(0, "hans", new ChatRevealedPlayer(HANS, "Hans", true));
        recording.revealIfStillCurrent(0, "klaus", new ChatRevealedPlayer(KLAUS, "Klaus", true));
        recording.revealIfStillCurrent(0, "nick", new ChatRevealedPlayer(nick, "Nick", false));
        // Klaus has his stats already, Hans is still waiting for a throttle to lift
        recording.addPlayer(KLAUS, new HPlayer(KLAUS, "Klaus"));
        assertTrue(recording.loads.claim(HANS));
        PlayerLoads.Load waiting = recording.loads.open(HANS, "Hans", null);

        recording.rerenderTabList();

        assertFalse(recording.loads.begin(waiting), "replaced by a new one");
        assertEquals(HANS, asked.poll(5, TimeUnit.SECONDS));
        assertTrue(recording.isLoading(HANS));
        assertFalse(recording.isLoading(KLAUS));
        assertFalse(recording.isLoading(nick));
    }

    @Test
    void onlyThePlayersToKeepSurviveTheCleanUp() {
        HPlayer hans = new HPlayer(HANS, "Hans");
        this.world.addPlayer(HANS, hans);
        this.world.addPlayer(KLAUS, new HPlayer(KLAUS, "Klaus"));

        this.world.retainPlayers(Collections.singleton(HANS));

        assertSame(hans, this.world.getPlayerByUUID(HANS));
        assertNull(this.world.getPlayerByUUID(KLAUS));
        assertNull(this.world.getPlayerByName("Klaus"));
    }
}
