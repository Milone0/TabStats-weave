package tabstats.shout;

import org.junit.jupiter.api.io.TempDir;
import tabstats.config.TestConfig;
import tabstats.util.Gamemodes;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import tabstats.playerapi.PlayerLookup.Status;

import static org.junit.jupiter.api.Assertions.assertEquals;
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

    @Test
    void playersStillLoadingAreCountedButNotTheOwnTeams(@TempDir Path folder) {
        try (TestConfig ignored = new TestConfig(folder.resolve("config.json").toFile())) {
            TabSnapshot snapshot = new TabSnapshot(Arrays.asList(
                    ShoutPlayer.of("Me", "Red", true, null, Gamemodes.BEDWARS, false),
                    ShoutPlayer.of("Friend", "Red", false, null, Gamemodes.BEDWARS, false),
                    ShoutPlayer.of("Hans", "Blue", false, null, Gamemodes.BEDWARS, false),
                    ShoutPlayer.of("Shadow", "Blue", false, null, Gamemodes.BEDWARS, true)), "Red");
            List<ShoutPlayer> picked = new ArrayList<>();
            assertEquals(1, Shouter.pickGood(Gamemodes.BEDWARS, snapshot, picked, false));
            assertEquals(1, picked.size(), "a nick has nothing to wait for");
        }
    }

    @Test
    void aVersionOneUuidIsANick() {
        assertTrue(TabSnapshot.isNick(UUID.fromString("33333333-3333-1333-8333-333333333333")));
        assertFalse(TabSnapshot.isNick(UUID.fromString("33333333-3333-4333-8333-333333333333")));
    }
}
