package tabstats.listener;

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
import static org.junit.jupiter.api.Assertions.assertNull;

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
        assertEquals("RQ because of Shadow: Nicked", ChatColor.stripColor(AutoRequeueListener.reasonFor(NICK, Gamemodes.BEDWARS)));
    }
}
