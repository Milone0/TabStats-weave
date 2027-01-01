package tabstats.render;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.network.NetworkPlayerInfo;
import org.junit.jupiter.api.Test;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.api.stats.Stat;
import tabstats.playerapi.api.stats.StatString;
import tabstats.render.TabRow.LookupState;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TabRowsTest {
    private static TabRow row(String name, String team, String fkdr) {
        Map<String, Stat> stats = fkdr == null ? Collections.<String, Stat>emptyMap()
                : Collections.<String, Stat>singletonMap("FKDR", new StatString("FKDR", fkdr));
        return new TabRow(null, null, null, stats, name, team, LookupState.DONE);
    }

    private static List<String> sorted(TabRow... rows) {
        List<TabRow> list = new ArrayList<>(Arrays.asList(rows));
        TabRows.sortWithinTeams(list, "FKDR");
        List<String> names = new ArrayList<>();
        for (TabRow row : list) {
            names.add(row.name);
        }
        return names;
    }

    @Test
    void eachTeamIsSortedHighestFirstAndTheTeamsKeepTheirOrder() {
        assertEquals(Arrays.asList("r2", "r1", "b2", "b1"), sorted(
                row("r1", "red", "§71.5"), row("r2", "red", "§c10.2"),
                row("b1", "blue", "§73"), row("b2", "blue", "§640")));
    }

    @Test
    void rowsWithoutANumberGoToTheBottomOfTheirTeamInTheOrderTheyHad() {
        assertEquals(Arrays.asList("low", "loading", "dash", "other"), sorted(
                row("loading", "red", null), row("dash", "red", "§7-"), row("low", "red", "0.1"),
                row("other", "blue", "5")));
    }

    @Test
    void equalValuesKeepTheirOrder() {
        assertEquals(Arrays.asList("a", "b", "c"), sorted(row("a", "", "2"), row("b", "", "2"), row("c", "", "2")));
    }

    private static NetworkPlayerInfo listed(String name, int uuidVersion, long number) {
        return new NetworkPlayerInfo(new GameProfile(new UUID((long) uuidVersion << 12, number), name));
    }

    @Test
    void theCopiesOfAWinnerAreLeftOut() {
        NetworkPlayerInfo hans = listed("Hans", 4, 1);
        NetworkPlayerInfo nick = listed("Shadow", 1, 2);
        NetworkPlayerInfo other = listed("Peter", 2, 3);
        assertEquals(Arrays.asList(hans, nick, other), TabRows.withoutCopies(Arrays.asList(
                listed("Hans", 2, 4), hans, listed("Hans", 2, 5), nick, listed("Shadow", 2, 6), other)));
    }

    @Test
    void oneCopyStaysWhenThePlayerIsGone() {
        NetworkPlayerInfo first = listed("Hans", 2, 1);
        assertEquals(Collections.singletonList(first), TabRows.withoutCopies(Arrays.asList(first, listed("Hans", 2, 2))));
    }

    @Test
    void aRowIsLoadingOnlyWhileThereIsNothingToShow() {
        HPlayer bare = new HPlayer(UUID.randomUUID(), "Hans");
        assertEquals(LookupState.LOADING, TabRows.lookupState(null, true));
        assertEquals(LookupState.DONE, TabRows.lookupState(null, false), "never looked up yet");
        assertEquals(LookupState.FAILED, TabRows.lookupState(bare, false));

        bare.setNicked(true);
        assertEquals(LookupState.DONE, TabRows.lookupState(bare, false), "a nick says so in its name");
    }
}
