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

    @Test
    void aCommandThatCameTooFastIsTriedAgainButNotForever() {
        String spam = "Please don't spam the command!";
        AutoRequeueListener listener = new AutoRequeueListener();
        listener.entered(100_000L);
        assertFalse(listener.isTooFast(spam), "the player's own command");

        for (int i = 1; i <= 2; i++) {
            listener.sending("RQ because of the map Airshow", i * 110_000L);
            assertFalse(listener.isTooFast("[VIP] Hans: " + spam));
            assertTrue(listener.isTooFast(spam));
            assertNull(listener.getPendingReason());
            assertFalse(listener.isTooFast(spam), "another one of the player's");
        }
        listener.sending("RQ because of the map Airshow", 330_000L);
        assertFalse(listener.isTooFast(spam), "gives up, and tells that it failed");
        assertEquals("RQ because of the map Airshow", listener.getPendingReason());

        listener.entered(340_000L);
        listener.sending("RQ because of the map Airshow", 350_000L);
        assertTrue(listener.isTooFast(spam), "counted anew in the next lobby");
    }

    @Test
    void waitsAfterJoiningALobbyAndAfterACommand() {
        AutoRequeueListener listener = new AutoRequeueListener();
        listener.entered(100_000L);
        assertTrue(listener.isTooSoon(101_700L), "the player has just queued themselves");
        assertFalse(listener.isTooSoon(104_000L));

        listener.sending("RQ because of Shadow: Nicked", 104_000L);
        assertTrue(listener.isTooSoon(107_999L));
        assertFalse(listener.isTooSoon(108_000L));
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
