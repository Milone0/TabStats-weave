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
        assertEquals("NewName", HPlayer.fromApi(HANS, "NewName", whole).named("NewName").getPlayerName());
    }
}
