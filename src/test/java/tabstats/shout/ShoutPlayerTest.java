package tabstats.shout;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import tabstats.config.TagKind;
import tabstats.playerapi.HPlayer;
import tabstats.util.Gamemodes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.EnumSet;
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
        assertFalse(failed.describe().contains("no stats"));

        ShoutPlayer without = ShoutPlayer.unresolved("Klaus", false);
        assertFalse(without.isFailed());
        assertEquals("Klaus (no stats)", without.describe());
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
        com.google.gson.JsonObject whole = new JsonParser().parse("{\"player\":{\"displayname\":\"OldName\"}}").getAsJsonObject();
        HPlayer stats = HPlayer.fromApi(UUID.randomUUID(), "NewName", whole);
        assertEquals("NewName", player("NewName", stats).getName());
    }

    @Test
    void aTagCountsAheadOfTheStats() {
        ShoutPlayer loading = ShoutPlayer.of("Hans", null, false, null, Gamemodes.SKYWARS, false);
        assertFalse(loading.withTags(Collections.<TagKind>emptySet(), null).isLoaded());

        ShoutPlayer tagged = loading.withTags(EnumSet.of(TagKind.SNIPER), "Sniper");
        assertTrue(tagged.isLoaded() && tagged.isFlagged() && !tagged.isFailed());
        assertEquals("Hans Sniper", tagged.describeTag());
    }

    @Test
    void statsAndTagsAreToldApart() {
        JsonObject answer = new JsonParser().parse("{\"player\":{\"stats\":{\"Bedwars\":"
                + "{\"final_kills_bedwars\":25,\"final_deaths_bedwars\":2}}}}").getAsJsonObject();
        ShoutPlayer tagged = player("Hans", HPlayer.fromApi(UUID.randomUUID(), "Hans", answer))
                .withTags(EnumSet.of(TagKind.SNIPER), "Sniper (Urchin: queues after me)");
        assertTrue(tagged.describeStats("FKDR").contains("FKDR:12.5"), tagged.describeStats("FKDR"));
        assertFalse(tagged.describeStats("FKDR").contains("TAG"), tagged.describeStats("FKDR"));
        assertEquals(1, tagged.describeStats("FKDR", "FKDR").split("FKDR:", -1).length - 1);
        assertEquals("Sniper (Urchin: queues after me)", tagged.describeFlag());
    }
}
