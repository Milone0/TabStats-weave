package tabstats.util;

import org.junit.jupiter.api.Test;

import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RespawnWatchTest {
    private static final long BACK = 10_000L;

    private final RespawnWatch<String> watch = new RespawnWatch<>();

    private void respawn() {
        this.watch.update("p", true, BACK - 250L);
        this.watch.update("p", false, BACK);
    }

    @Test
    void whoeverNeverDiedDidNotRespawn() {
        this.watch.update("p", false, BACK);
        assertTrue(this.watch.atSpawn(BACK + RespawnWatch.SETTLE_MS).isEmpty());
    }

    @Test
    void thePositionCountsForAShortWhileOnly() {
        respawn();
        this.watch.update("p", false, BACK + 250L);
        assertTrue(this.watch.atSpawn(BACK + RespawnWatch.SETTLE_MS - 1L).isEmpty());
        assertEquals(Collections.singletonList("p"), this.watch.atSpawn(BACK + RespawnWatch.SETTLE_MS));
        assertTrue(this.watch.atSpawn(BACK + RespawnWatch.EXPIRE_MS + 1L).isEmpty());
    }

    @Test
    void aRespawnNobodyWatchedDoesNotCount() {
        this.watch.update("p", true, BACK - RespawnWatch.MAX_GAP_MS - 1L);
        this.watch.update("p", false, BACK);
        assertTrue(this.watch.atSpawn(BACK + RespawnWatch.SETTLE_MS).isEmpty());
    }

    @Test
    void dyingAgainOrBeingFoundEndsIt() {
        respawn();
        this.watch.done("p");
        assertTrue(this.watch.atSpawn(BACK + 1_000L).isEmpty());

        respawn();
        this.watch.update("p", true, BACK + 400L);
        assertTrue(this.watch.atSpawn(BACK + 1_000L).isEmpty());
    }
}
