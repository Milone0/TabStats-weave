package tabstats.listener;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import tabstats.config.RequeueSettings;
import tabstats.playerapi.HPlayer;
import tabstats.shout.ShoutPlayer;
import tabstats.util.ChatColor;
import tabstats.util.Gamemodes;

import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class AutoRequeueListenerTest {
    private static final ShoutPlayer LOADING = ShoutPlayer.of("Loading", null, false, null, Gamemodes.BEDWARS, false);
    private static final ShoutPlayer NICK = ShoutPlayer.of("Shadow", null, false, null, Gamemodes.BEDWARS, true);

    private final RequeueSettings settings = new RequeueSettings();

    @Test
    void aLobbyIsLeftForANickButNotForWhoIsStillLoading() {
        assertEquals("Shadow", AutoRequeueListener.findDodged(Arrays.asList(LOADING, NICK), Gamemodes.BEDWARS,
                this.settings, name -> false).getName());
        assertNull(AutoRequeueListener.findDodged(Collections.singletonList(LOADING), Gamemodes.BEDWARS, this.settings, name -> false));
    }

    @Test
    void neverForTheOwnParty() {
        assertNull(AutoRequeueListener.findDodged(Collections.singletonList(NICK), Gamemodes.BEDWARS, this.settings, "Shadow"::equals));
    }

    @Test
    void notForWhomNothingIsKnownAbout() {
        ShoutPlayer failed = ShoutPlayer.of("Hans", null, false, new HPlayer(UUID.randomUUID(), "Hans"), Gamemodes.BEDWARS, false);
        assertNull(AutoRequeueListener.findDodged(Collections.singletonList(failed), Gamemodes.BEDWARS, this.settings, name -> false));
    }

    @Test
    void theReasonNamesThePlayerAndWhatIsWrongWithThem() {
        assertEquals("RQ because of Shadow: Nicked", ChatColor.stripColor(AutoRequeueListener.reasonFor(NICK, Gamemodes.BEDWARS, this.settings)));
    }

    @Test
    void theReasonNamesOnlyTheStatsThatMetTheRules() {
        ShoutPlayer hans = withStats();
        assertEquals("RQ because of Hans: FKDR:12.5", reason(hans));

        this.settings.setMinimum(Gamemodes.BEDWARS, "WINS", 1000.0);
        assertEquals("RQ because of Hans: FKDR:12.5", reason(hans), "40 wins are too few");

        this.settings.setMinimum(Gamemodes.BEDWARS, "WINS", 40.0);
        String both = reason(hans);
        assertTrue(both.contains("FKDR:12.5") && both.contains("WINS:40") && !both.contains("STAR") && !both.contains("WLR"), both);
        this.settings.setMatchAll(true);
        assertEquals(both, reason(hans));
    }

    @Test
    void aRefusedCommandForgetsItsReason() {
        String refusal = "Only the party leader can warp you into a game! Have them click an NPC or /party leave";
        AutoRequeueListener listener = new AutoRequeueListener();
        assertFalse(listener.isRefusal(refusal), "the player's own command");

        listener.sending("RQ because of Shadow: Nicked", 0L);
        assertFalse(listener.isRefusal("[VIP] Hans: " + refusal));
        assertFalse(listener.isRefusal("Sending you to mini85CD!"));
        assertEquals("RQ because of Shadow: Nicked", listener.getPendingReason());

        assertTrue(listener.isRefusal(refusal));
        assertNull(listener.getPendingReason());
        assertFalse(listener.isRefusal(refusal), "told once");
    }

    private static ShoutPlayer withStats() {
        JsonObject answer = new JsonParser().parse("{\"player\":{\"stats\":{\"Bedwars\":{\"final_kills_bedwars\":25,"
                + "\"final_deaths_bedwars\":2,\"wins_bedwars\":40,\"losses_bedwars\":10}}}}").getAsJsonObject();
        return ShoutPlayer.of("Hans", null, false, HPlayer.fromApi(UUID.randomUUID(), "Hans", answer), Gamemodes.BEDWARS, false);
    }

    private String reason(ShoutPlayer player) {
        return ChatColor.stripColor(AutoRequeueListener.reasonFor(player, Gamemodes.BEDWARS, this.settings));
    }
}
