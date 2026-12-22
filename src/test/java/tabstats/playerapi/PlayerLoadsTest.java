package tabstats.playerapi;

import org.junit.jupiter.api.Test;
import tabstats.playerapi.PlayerLoads.Load;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerLoadsTest {
    private static final UUID PLAYER = UUID.randomUUID();

    private final PlayerLoads loads = new PlayerLoads();

    private Load open() {
        assertTrue(this.loads.claim(PLAYER));
        Load load = this.loads.open(PLAYER, "Player", null);
        assertNotNull(load);
        return load;
    }

    @Test
    void aRecheckDoesNotStartARunningRequestAgain() {
        Load load = open();
        assertTrue(this.loads.begin(load));

        this.loads.releaseIdle();

        assertTrue(load.isInterrupted());
        assertFalse(this.loads.claim(PLAYER), "the request is still out");
        assertNull(this.loads.open(PLAYER, "Player", null));

        this.loads.finish(load);
        assertTrue(this.loads.claim(PLAYER));
        assertNotNull(this.loads.open(PLAYER, "Player", null));
    }

    @Test
    void aRecheckReplacesALoadThatIsOnlyWaiting() {
        Load waiting = open();
        assertTrue(this.loads.begin(waiting));
        assertFalse(this.loads.pause(waiting));

        this.loads.releaseIdle();
        Load fresh = open();

        assertFalse(this.loads.begin(waiting), "the old retry must not run next to the new load");
        this.loads.finish(waiting);
        assertTrue(this.loads.isClaimed(PLAYER), "nor end the new load's claim");
        assertTrue(this.loads.begin(fresh));
    }

    @Test
    void anInterruptedLoadIsToldNotToWaitButOnlyOnce() {
        Load load = open();
        this.loads.begin(load);
        this.loads.releaseIdle();

        assertTrue(this.loads.pause(load));
        assertTrue(this.loads.begin(load));
        assertFalse(this.loads.pause(load));
    }

    @Test
    void aPlayerWithoutDataIsLeftAloneUntilTheNextRecheck() {
        Load load = open();
        this.loads.begin(load);
        this.loads.settle(load);
        assertFalse(this.loads.claim(PLAYER));

        this.loads.releaseIdle();
        assertTrue(this.loads.claim(PLAYER));
    }

    @Test
    void aLostClaimStillDoesNotLeadToASecondLoad() {
        Load load = open();
        this.loads.begin(load);
        this.loads.release(PLAYER);

        assertTrue(this.loads.claim(PLAYER));
        assertNull(this.loads.open(PLAYER, "Player", null));

        this.loads.finish(load);
        assertFalse(this.loads.isClaimed(PLAYER), "the claim ends with the load that is out");
    }
}
