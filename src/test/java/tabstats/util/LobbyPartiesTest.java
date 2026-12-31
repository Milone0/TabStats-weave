package tabstats.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LobbyPartiesTest {
    private static final String SELF = "Milone0";
    private static final String NICK = "MyNick";
    /** Long enough after the last line for its group to be closed. */
    private static final long LATER = LobbyParties.BURST_GAP_MS + 1;

    private LobbyParties parties;

    @BeforeEach
    void freshLobby() {
        this.parties = new LobbyParties();
    }

    private static boolean isSelf(String name) {
        return name.equalsIgnoreCase(SELF) || name.equalsIgnoreCase(NICK);
    }

    private void line(String text, long at) {
        this.parties.offer(text, false, LobbyPartiesTest::isSelf, at);
    }

    /** A line whose name is written in §k. */
    private void scrambled(String text, long at) {
        this.parties.offer(text, true, LobbyPartiesTest::isSelf, at);
    }

    /** Logged on 2026-12-27 without a party: the stranger was shown as a nicked party member. */
    @Test
    void anUnreadableNameIsNeverTheOwnParty() {
        this.parties.enterWorld("lobby", 0);
        scrambled("eA9td3i671JI has joined (8/16)!", 1);
        line("Milone0 has joined (9/16)!", 2);
        assertTrue(ownParty(4, 2 + LATER).isEmpty());
        scrambled("aaa has joined (10/16)!", 20_000);
        scrambled("bbb has joined (11/16)!", 20_010);
        assertEquals(1, full(2, 20_010 + LATER));
    }

    @Test
    void aStrangerArrivingWithThePartyIsToldApartByTheUnreadableName() {
        line("Milone0 has joined (6/16)!", 0);
        line("PartyNick has joined (7/16)!", 10);
        scrambled("LtSfGpQWP has joined (8/16)!", 20);
        assertEquals(Collections.singletonList("PartyNick"), ownParty(2, 20 + LATER));
    }

    private int full(int teamSize, long at) {
        return this.parties.fullParties(teamSize, LobbyPartiesTest::isSelf, at);
    }

    /** A Doubles lobby as it was logged, own party first. */
    @Test
    void duoPartiesAreCountedAndTheOwnOneIsNot() {
        line("Aqualotial has joined (7/16)!", 0);
        line("Milone0 has joined (8/16)!", 100);
        line("XoiObjm5pujswd has joined (9/16)!", 9_000);
        line("0zPSTWyOjNmW has joined (10/16)!", 9_200);
        line("SmE has quit!", 11_000);
        line("PGNn91rfimoC has joined (10/16)!", 20_000);
        line("s8CwS6qBvA6 has joined (11/16)!", 20_300);
        line("DKRBQGevq has joined (12/16)!", 25_000);

        assertTrue(this.parties.isWaiting());
        assertEquals(2, full(2, 25_000 + LATER));
    }

    /** Nicked in an earlier start of Minecraft: no line names anyone the mod knows. */
    @Test
    void whoeverArrivesWithThePlayerIsTheirPartyAlsoUnderAnUnknownNick() {
        this.parties.enterWorld("lobby", 1_000);
        line("OldNick has joined (5/16)!", 1_010);
        line("PartyNick has joined (6/16)!", 1_050);
        assertEquals(0, full(2, 1_050 + LATER));
        assertEquals(Collections.emptyList(), this.parties.takeOwnPartyNames(2, LobbyPartiesTest::isSelf, 9_000, name -> false),
                "one of them is the player");

        line("aaa has joined (7/16)!", 10_000);
        line("bbb has joined (8/16)!", 10_100);
        assertEquals(1, full(2, 10_100 + LATER));
    }

    @Test
    void strangersJustAheadOfThePlayerAreCountedOnceThePlayerIsSeen() {
        this.parties.enterWorld("lobby", 1_000);
        line("aaa has joined (5/16)!", 1_010);
        line("bbb has joined (6/16)!", 1_050);
        line("Milone0 has joined (7/16)!", 1_050 + LATER);
        assertEquals(1, full(2, 9_000));
    }

    @Test
    void laterGroupsAreNeverPresumedToBeThePlayers() {
        this.parties.enterWorld("lobby", 1_000);
        line("aaa has joined (5/16)!", 1_000 + LobbyParties.ARRIVAL_MS + 1);
        line("bbb has joined (6/16)!", 1_000 + LobbyParties.ARRIVAL_MS + 2);
        assertEquals(1, full(2, 9_000));
    }

    @Test
    void aSoloPlayerIsNoParty() {
        line("DKRBQGevq has joined (12/16)!", 0);
        line("he9SOoht has joined (14/16)!", 5_000);
        assertEquals(0, full(2, 5_000 + LATER));
    }

    @Test
    void twoStrangersNotQuiteTogetherAreNoParty() {
        line("aaa has joined (5/16)!", 0);
        line("bbb has joined (6/16)!", LobbyParties.BURST_GAP_MS + 200);
        assertEquals(0, full(2, 10_000));
    }

    @Test
    void aPartyStillJoiningIsNotCountedYet() {
        line("eLAX3i78W has joined (13/16)!", 0);
        line("FZrMXU has joined (14/16)!", 200);
        assertEquals(0, full(2, 300), "the group might still grow");
        assertEquals(1, full(2, 200 + LATER));
    }

    @Test
    void onlyFullPartiesCount() {
        line("aaa has joined (5/16)!", 0);
        line("bbb has joined (6/16)!", 100);
        assertEquals(0, full(4, LATER), "two together are no full party in 4v4v4v4");

        line("ccc has joined (7/16)!", 10_000);
        line("ddd has joined (8/16)!", 10_100);
        line("eee has joined (9/16)!", 10_200);
        line("fff has joined (10/16)!", 10_300);
        assertEquals(1, full(4, 10_300 + LATER));
    }

    @Test
    void twoPartiesArrivingTogetherCountTwice() {
        line("aaa has joined (5/16)!", 0);
        line("bbb has joined (6/16)!", 100);
        line("ccc has joined (7/16)!", 200);
        line("ddd has joined (8/16)!", 300);
        assertEquals(2, full(2, 300 + LATER));
    }

    /** A 3v3v3v3 lobby of 2026-12-05: a party came, and left under three new made-up names. */
    @Test
    void aPartyLeavingUnderNewNamesIsNoLongerCounted() {
        line("BCroissant1000 has joined (1/12)!", 0);
        line("Aevsies has joined (2/12)!", 0);
        line("Milone0 has joined (3/12)!", 0);
        line("Fd6idUybhnuQBV has joined (4/12)!", 4_000);
        line("MI28Jw has joined (5/12)!", 4_000);
        line("4J0tcnTXxZElrs has joined (6/12)!", 4_000);
        assertEquals(1, full(3, 4_000 + LATER));

        line("ZAs9dwnU has quit!", 11_000);
        line("E429eM1YMFI has quit!", 11_000);
        line("s4ynE3o has quit!", 11_000);
        assertEquals(0, full(3, 11_000 + LATER));

        line("6qumX8GL has joined (4/12)!", 15_000);
        assertEquals(0, full(3, 15_000 + LATER));
    }

    @Test
    void quitsOneByOneTakeNoPartyOff_butTheLobbyCountDoes() {
        line("aaa has joined (1/16)!", 0);
        line("Milone0 has joined (2/16)!", 0);
        line("bbb has joined (3/16)!", 5_000);
        line("ccc has joined (4/16)!", 5_000);
        line("ddd has joined (5/16)!", 9_000);
        assertEquals(1, full(2, 9_000 + LATER));

        // A solo leaving is no party leaving
        line("x1 has quit!", 12_000);
        assertEquals(1, full(2, 12_000 + LATER));

        // But with only the own party left, no stranger party can still be here
        line("x2 has quit!", 15_000);
        assertEquals(0, full(2, 15_000 + LATER));
    }

    /** A Doubles lobby of 2026-12-06: two left before a pair came, so they cannot have been that pair. */
    @Test
    void quitsBeforeAPartyCameDoNotTakeItOff() {
        line("Milone0 has joined (7/16)!", 0);
        line("gourmands has joined (8/16)!", 0);
        line("quJWr0ssj has joined (9/16)!", 14_000);
        line("Lno4EwxxEfTx has quit!", 18_000);
        line("81LwMmcBYX2 has quit!", 18_000);
        line("jfWIaUTI has joined (8/16)!", 29_000);
        line("3EkPEs has joined (9/16)!", 29_000);

        assertEquals(1, full(2, 29_000 + LATER));
    }

    @Test
    void theOwnPartyLeavingAndComingBackIsNoStrangerParty() {
        line("Milone0 has joined (1/16)!", 0);
        line("Mate_1 has joined (2/16)!", 0);
        line("Mate_1 has quit!", 5_000);
        line("Mate_1 has joined (2/16)!", 9_000);
        assertEquals(0, full(2, 9_000 + LATER));
    }

    @Test
    void playersFromBeforeTheJoinAreIgnored() {
        line("Milone0 has joined (13/16)!", 0);
        line("bYlGu7 has quit!", 4_000);
        assertEquals(0, full(2, 4_000 + LATER));
    }

    @Test
    void soloModesHaveNoParties() {
        line("aaa has joined (5/16)!", 0);
        line("bbb has joined (6/16)!", 100);
        assertEquals(0, full(1, LATER));
        assertEquals(0, full(0, LATER));
    }

    @Test
    void aNewWorldStartsOver() {
        Object lobby = new Object();
        this.parties.enterWorld(lobby, -10_000);
        line("aaa has joined (5/16)!", 0);
        line("bbb has joined (6/16)!", 100);
        assertEquals(1, full(2, 100 + LATER));

        this.parties.enterWorld(lobby);
        assertEquals(1, full(2, 100 + LATER), "the same world keeps its count");

        this.parties.enterWorld(new Object(), -10_000);
        assertEquals(0, full(2, 100 + LATER));
        assertFalse(this.parties.isWaiting());
    }

    @Test
    void theCountdownTellsOfALobbyToo() {
        line("The game starts in 1 second!", 0);
        assertTrue(this.parties.isWaiting());
        assertEquals(0, full(2, LATER));

        this.parties.reset();
        assertFalse(this.parties.isWaiting());
    }

    @Test
    void otherChatIsIgnored() {
        line("Hans: The game starts in 20 seconds!", 0);
        line("Hans: has joined (1/2)!", 0);
        assertFalse(this.parties.isWaiting());
    }

    private List<String> ownParty(int teamSize, long at) {
        return this.parties.takeOwnPartyNames(teamSize, LobbyPartiesTest::isSelf, at, name -> false);
    }

    /** A nicked party member's join line, as logged in a Doubles lobby on 2026-11-30. */
    @Test
    void theOwnPartyIsHandedOutOnceWithItsSpelling() {
        line("Milone0 has joined (9/16)!", 0);
        line("ameliehall2012 has joined (10/16)!", 100);
        line("aTy7c has joined (9/16)!", 18_000);

        assertEquals(Collections.singletonList("ameliehall2012"), ownParty(2, 18_000 + LATER));
        assertTrue(ownParty(2, 30_000).isEmpty());
        // Still not counted as a party of strangers
        assertEquals(0, full(2, 30_000));
    }

    @Test
    void theOwnPartyWaitsForTheTeamSize() {
        line("Milone0 has joined (9/16)!", 0);
        line("ameliehall2012 has joined (10/16)!", 100);

        assertTrue(ownParty(0, LATER + 100).isEmpty());
        assertEquals(Collections.singletonList("ameliehall2012"), ownParty(2, LATER + 200));
    }

    @Test
    void aMemberWhoComesBackIsHandedOutAgainAndCountsAsNoStranger() {
        line("Milone0 has joined (1/16)!", 0);
        line("Unknown_Party has joined (2/16)!", 0);
        assertEquals(Collections.singletonList("Unknown_Party"), ownParty(2, LATER));

        line("Unknown_Party has quit!", 5_000);
        line("Unknown_Party has joined (2/16)!", 9_000);

        assertEquals(Collections.singletonList("Unknown_Party"), ownParty(2, 9_000 + LATER));
        assertEquals(0, full(2, 9_000 + LATER));
    }

    @Test
    void aMemberWhoLeavesBeforeBeingShownIsNotShown() {
        line("Milone0 has joined (1/16)!", 0);
        line("Unknown_Party has joined (2/16)!", 0);
        line("Unknown_Party has quit!", LATER);

        assertTrue(ownParty(2, LATER + 100).isEmpty());
    }

    /** More players than one team arrived with the player, and the tab names none of them. */
    @Test
    void aGroupBiggerThanATeamRevealsNobody() {
        line("Milone0 has joined (1/16)!", 0);
        line("PIGGYPOWER357 has joined (2/16)!", 0);
        line("silverdragon3i5 has joined (3/16)!", 0);

        assertTrue(ownParty(2, LobbyParties.SETTLE_MS).isEmpty());
        assertTrue(ownParty(2, 60_000).isEmpty());
        assertEquals(java.util.Arrays.asList("PIGGYPOWER357", "silverdragon3i5"), sorted(freshOwnParty(4)));
    }

    /** The same three lines as above, looked at in a 4v4v4v4 lobby instead. */
    private List<String> freshOwnParty(int teamSize) {
        this.parties = new LobbyParties();
        line("Milone0 has joined (1/16)!", 0);
        line("PIGGYPOWER357 has joined (2/16)!", 0);
        line("silverdragon3i5 has joined (3/16)!", 0);
        return ownParty(teamSize, LATER);
    }

    private static List<String> sorted(List<String> names) {
        List<String> copy = new java.util.ArrayList<>(names);
        Collections.sort(copy);
        return copy;
    }

    /** The 4v4v4v4 lobby of 2026-12-05: a stranger arrived with the party, the nick sat inside it. */
    private static final Set<String> TAB = new HashSet<>(Arrays.asList("twilightbuilds", "gemynds", "milone0"));

    private void partyOfFourAndAStranger() {
        line("TwilightBuilds has joined (6/16)!", 0);
        line("gemynds has joined (7/16)!", 0);
        line("TheoLazyWild has joined (8/16)!", 0);
        line("Milone0 has joined (9/16)!", 0);
        line("LtSfGpQWP has joined (10/16)!", 0);
    }

    private List<String> ownPartyWithTab(long at) {
        return this.parties.takeOwnPartyNames(4, LobbyPartiesTest::isSelf, at, name -> TAB.contains(name.toLowerCase(Locale.ROOT)));
    }

    @Test
    void aStrangerArrivingWithThePartyIsToldApartByTheTab() {
        partyOfFourAndAStranger();

        // The tab gets a moment to list the party first
        assertTrue(ownPartyWithTab(LATER).isEmpty());
        // The listed ones come out too - the tab shows them already, so they are skipped later
        assertEquals(Arrays.asList("TwilightBuilds", "gemynds", "TheoLazyWild"), ownPartyWithTab(LobbyParties.SETTLE_MS));
        assertTrue(ownPartyWithTab(60_000).isEmpty());
    }

    @Test
    void theStrangerWhoArrivedWithThePartyIsNotShownWhenComingBack() {
        partyOfFourAndAStranger();
        ownPartyWithTab(LobbyParties.SETTLE_MS);

        line("LtSfGpQWP has quit!", 5_000);
        line("LtSfGpQWP has joined (10/16)!", 9_000);
        line("TheoLazyWild has quit!", 10_000);
        line("TheoLazyWild has joined (10/16)!", 12_000);

        assertEquals(Collections.singletonList("TheoLazyWild"), ownPartyWithTab(20_000));
    }

    @Test
    void aRunLongerThanATeamRevealsNobody() {
        line("TwilightBuilds has joined (6/16)!", 0);
        line("gemynds has joined (7/16)!", 0);
        line("TheoLazyWild has joined (8/16)!", 0);
        line("LtSfGpQWP has joined (9/16)!", 0);
        line("Milone0 has joined (10/16)!", 0);

        assertTrue(ownPartyWithTab(LobbyParties.SETTLE_MS).isEmpty());
    }

    @Test
    void aNewWorldForgetsTheOwnParty() {
        line("Milone0 has joined (9/16)!", 0);
        line("ameliehall2012 has joined (10/16)!", 100);
        this.parties.reset();

        assertTrue(ownParty(2, LATER + 100).isEmpty());
    }

    @Test
    void theOwnPartyIsRecognisedByTheNickToo() {
        line("Aqualotial has joined (7/16)!", 0);
        line("MyNick has joined (8/16)!", 100);

        assertEquals(0, full(2, 100 + LATER));
        assertEquals(Collections.singletonList("Aqualotial"), this.parties.takeOwnPartyNames(
                2, LobbyPartiesTest::isSelf, 100 + LATER, name -> false));
    }

    @Test
    void theNickMarksTheOwnPartyInAGroupBiggerThanATeam() {
        line("MyNick has joined (6/16)!", 0);
        line("Aqualotial has joined (7/16)!", 100);
        line("LtSfGpQWP has joined (8/16)!", 200);

        // The tab lists the friend, but the player only under the real name
        assertEquals(Collections.singletonList("Aqualotial"), this.parties.takeOwnPartyNames(
                2, LobbyPartiesTest::isSelf, 200 + LATER + LobbyParties.SETTLE_MS, "Aqualotial"::equals));
    }

    @Test
    void aLobbyIsStartingFromTheEndOfItsCountdownOn() {
        LobbyParties lobby = new LobbyParties();
        lobby.offer("Hans has joined (3/8)!", false, name -> false, 1_000L);
        assertFalse(lobby.isStarting(1_000L), "no countdown yet");
        lobby.offer("The game starts in 5 seconds!", false, name -> false, 10_000L);
        assertFalse(lobby.isStarting(13_000L));
        assertTrue(lobby.isStarting(14_000L), "a command would come too late");
        assertTrue(lobby.isStarting(25_000L), "in the cages of SkyWars");
        lobby.offer("We don't have enough players! Start cancelled.", false, name -> false, 26_000L);
        assertFalse(lobby.isStarting(26_000L));
        lobby.offer("The game starts in 1 second!", false, name -> false, 30_000L);
        lobby.reset();
        assertFalse(lobby.isStarting(40_000L));
    }

    @Test
    void whoWritesUnderTheNameTheyJoinedWithIsOfTheOwnParty() {
        // Three who queue for teams of two: no team of theirs can be told, but they are no strangers
        line("Milone0 has joined (6/16)!", 0);
        line("Friend has joined (7/16)!", 10);
        line("Other has joined (8/16)!", 20);
        line("LateNick has joined (9/16)!", 20_000);
        scrambled("Xy12 has joined (10/16)!", 30_000);
        ownParty(2, 30_000 + LATER);
        assertTrue(this.parties.isOwnParty("friend"));
        assertTrue(this.parties.isOwnParty("LateNick"));
        assertFalse(this.parties.isOwnParty("Xy12"));
        assertFalse(this.parties.isOwnParty("Stranger"));
        this.parties.reset();
        assertFalse(this.parties.isOwnParty("Friend"));
    }
}
