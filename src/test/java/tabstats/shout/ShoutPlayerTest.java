package tabstats.shout;

import org.junit.jupiter.api.Test;
import tabstats.playerapi.HPlayer;
import tabstats.util.Gamemodes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ShoutPlayerTest {
    private static ShoutPlayer player(String name, HPlayer stats) {
        return ShoutPlayer.of(name, "Red", false, stats, Gamemodes.BEDWARS, false);
    }

    /** What is left of a player whose lookup gave up. */
    private static HPlayer bare(String name) {
        return new HPlayer(UUID.randomUUID(), name);
    }

    @Test
    void aFailedLookupIsNotTheSameAsNoStats() {
        ShoutPlayer failed = player("Hans", bare("Hans"));
        assertTrue(failed.isFailed());
        assertTrue(failed.isLoaded(), "nothing more to wait for");
        assertFalse(failed.describe(false).contains("no stats"));

        ShoutPlayer without = ShoutPlayer.unresolved("Klaus", false);
        assertFalse(without.isFailed());
        assertEquals("Klaus (no stats)", without.describe(false));
    }

    @Test
    void aNickAndAPlayerStillLoadingHaveNotFailed() {
        HPlayer nick = bare("Hans");
        nick.setNicked(true);
        assertFalse(player("Hans", nick).isFailed());
        assertFalse(player("Hans", null).isFailed());
    }

    @Test
    void onlyFailedPlayersAreLeftOutOfAShout() {
        ShoutPlayer loading = player("Klaus", null);
        ShoutPlayer without = ShoutPlayer.unresolved("Peter", false);
        List<ShoutPlayer> players = new ArrayList<>(Arrays.asList(player("Hans", bare("Hans")), loading, without));

        assertEquals(Collections.singletonList("Hans"), Shouter.takeOutFailed(players));
        assertEquals(Arrays.asList(loading, without), players);
    }

    @Test
    void theNameIsTheOneTheGameShowsAlsoAfterARename() {
        com.google.gson.JsonObject whole = new com.google.gson.JsonParser().parse("{\"player\":{\"displayname\":\"OldName\"}}").getAsJsonObject();
        HPlayer stats = HPlayer.fromApi(UUID.randomUUID(), "NewName", whole);
        assertEquals("NewName", player("NewName", stats).getName());
    }
}
