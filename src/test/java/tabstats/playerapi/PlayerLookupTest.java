package tabstats.playerapi;

import com.google.gson.JsonParser;
import com.google.gson.JsonObject;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class PlayerLookupTest {
    private static final UUID HANS = UUID.fromString("11111111-1111-4111-8111-111111111111");

    private final HPlayer hans = new HPlayer(HANS, "Hans");

    @AfterEach
    void forget() {
        PlayerLookup.clearCache();
    }

    @Test
    void anAnswerIsRememberedForAWhile() {
        PlayerLookup.remember("Hans", this.hans, PlayerLookup.generation());
        assertSame(this.hans, PlayerLookup.getRecentByUuid(HANS));
    }

    @Test
    void anAnswerOfTheOldSourceIsNotRememberedAfterASwitch() {
        int askedIn = PlayerLookup.generation();
        PlayerLookup.clearCache();
        PlayerLookup.remember("Hans", this.hans, askedIn);
        assertNull(PlayerLookup.getRecentByUuid(HANS));
    }

    @Test
    void theCurrentNameReplacesTheOldOneOfTheApi() {
        JsonObject whole = new JsonParser().parse("{\"player\":{\"displayname\":\"OldName\"}}").getAsJsonObject();
        assertEquals("NewName", HPlayer.fromApi(HANS, "NewName", whole).getPlayerName());
    }

    @Test
    void aPauseSaysHowLongItLasts() {
        assertEquals("the stats source is paused, try again in 1s", PlayerLookup.Result.paused("Hans", 0L).getReason());
        assertEquals("the stats source is paused, try again in 13s", PlayerLookup.Result.paused("Hans", 12_001L).getReason());
        assertEquals("the stats source is paused, try again in 1 minute", PlayerLookup.Result.paused("Hans", 60_000L).getReason());
        assertEquals("the stats source is paused, try again in 5 minutes", PlayerLookup.Result.paused("Hans", 290_000L).getReason());
    }
}
