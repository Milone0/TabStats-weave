package tabstats.shout;

import org.junit.jupiter.api.Test;
import tabstats.playerapi.PlayerLookup.Status;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShouterTest {
    @Test
    void onlyWhatIsKnownAboutAPlayerIsShouted() {
        assertTrue(Shouter.saysSomething(Status.OK));
        assertTrue(Shouter.saysSomething(Status.UNKNOWN_NAME), "a nick");
        assertTrue(Shouter.saysSomething(Status.NO_HYPIXEL_DATA));
    }

    @Test
    void aLookupThatDidNotGetThroughIsNotShoutedAsNoStats() {
        for (Status status : new Status[]{Status.FAILED, Status.RATE_LIMITED, Status.COOLDOWN, Status.NOT_CACHED}) {
            assertFalse(Shouter.saysSomething(status), status.name());
            assertFalse(status.getReason().isEmpty(), "the player is told why");
        }
    }
}
