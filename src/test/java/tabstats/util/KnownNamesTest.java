package tabstats.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class KnownNamesTest {
    private static final Collection<String> NONE = Collections.emptyList();
    private final KnownNames names = new KnownNames();

    private String complete(String typed) {
        return complete(typed, 0L);
    }

    private String complete(String typed, long now) {
        List<String> found = this.names.complete(typed, NONE, NONE, "Me"::equals, now);
        return found.isEmpty() ? null : found.get(0);
    }

    @Test
    void whoJustWroteOrInvitedComesFirstForAWhile() {
        this.names.setParty(Arrays.asList("HansParty", "Me"));
        assertEquals("HansParty", complete("hans"));
        this.names.offer("From [MVP++] Hans_1: hey", 0L);
        assertEquals("Hans_1", complete("hans"));
        assertEquals("Hans_1", complete(""), "nothing typed yet");
        this.names.offer("-----------------------------\n[VIP] HansInvite has invited you to join their party!\n"
                + "You have 60 seconds to accept. Click here to join!\n-----------------------------", 1L);
        assertEquals("HansInvite", complete("HANS", 1L));
        this.names.offer("From Hans_1: again", 2L);
        assertEquals("Hans_1", complete("hans", 2L));
        assertEquals("HansParty", complete("hans", 2L + KnownNames.CONTACT_MS));
    }

    @Test
    void allThatFitComeOnceInOrder() {
        this.names.offer("From Hans3: hi", 0L);
        this.names.setParty(Arrays.asList("Hans2", "Peter"));
        this.names.meet(Arrays.asList("Hans3", "Hans1"), 1L, true);
        assertEquals(Arrays.asList("Hans3", "Hans2", "Hans1", "Hans4"),
                this.names.complete("ha", NONE, Arrays.asList("Hans4", "hans2"), "Me"::equals, 0L));
    }

    @Test
    void thePartyIsFollowed() {
        this.names.offer("You have joined [MVP+] Leader's party!", 0L);
        this.names.offer("You'll be partying with: [MVP+] iqpanda, [MVP++] Rumukh", 0L);
        this.names.offer("[MVP++] otDewier joined the party.", 0L);
        assertEquals("Leader", complete("le"));
        assertEquals("iqpanda", complete("iq"));
        assertEquals("Rumukh", complete("ru"));
        assertEquals("otDewier", complete("ot"));
        this.names.offer("[MVP+] iqpanda has left the party.", 0L);
        assertNull(complete("iq"));
        this.names.offer("[MVP++] Rumukh was removed from your party because they disconnected.", 0L);
        assertNull(complete("ru"));
        this.names.offer("The party was disbanded because the party leader disconnected.", 0L);
        assertNull(complete("le"));

        this.names.offer("Party Members: [MVP++] FlawlessRNG \u25CF [VIP+] Milone0 \u25CF ", 0L);
        assertEquals("FlawlessRNG", complete("fl"));
        assertEquals("Milone0", complete("mi"));
        this.names.offer("You have been kicked from the party by [VIP] w292 ", 0L);
        assertNull(complete("fl"));
    }

    @Test
    void aListThatIsCutOffHasNoOrdinaryWords() {
        this.names.offer("You'll be partying with: [VIP] Hans, Peter, and 5 other players!", 0L);
        assertEquals("Peter", complete("p"));
        assertNull(complete("an"));
        assertNull(complete("ot"));
    }

    @Test
    void nobodyGetsInByWritingSuchALine() {
        this.names.offer("[VIP] Someone: From Faker: hi", 0L);
        this.names.offer("Party > [VIP] Writer: You left the party.", 0L);
        assertNull(complete("fa"));
        assertEquals("Writer", complete("wr"));
    }

    @Test
    void theLastRoundIsKeptAndTheOneBeforeIsNot() {
        this.names.meet(Arrays.asList("Alpha"), 1L, true);
        this.names.meet(Arrays.asList("Beta"), 2L, true);
        assertEquals("Alpha", complete("al"));
        this.names.meet(Arrays.asList("Gamma"), 3L, true);
        assertNull(complete("al"));
        assertEquals("Beta", complete("be"));
        assertEquals("Gamma", complete("ga"));
    }

    @Test
    void comingBackIntoARoundKeepsTheOneBefore() {
        this.names.meet(Arrays.asList("Alpha"), 1L, true);
        this.names.meet(Arrays.asList("Beta", "Gamma", "Delta"), 2L, true);
        this.names.meet(Arrays.asList("Beta", "Gamma"), 3L, false);
        assertEquals("Alpha", complete("al"));
        assertEquals("Delta", complete("de"));
        this.names.meet(Arrays.asList("Omega", "Beta", "Zeta"), 4L, false);
        assertNull(complete("al"));
    }

    @Test
    void aLeaderWhoLeavesIsGone() {
        this.names.setParty(Arrays.asList("Bob", "Bobby"));
        this.names.offer("The party was transferred to [VIP+] Bobby because [MVP+] Bob left", 0L);
        assertEquals("Bobby", complete("bo"));
        assertEquals("Bobby", complete("bob"));
    }

    @Test
    void aFullNameComesLastAndTheOwnNever() {
        this.names.setParty(Arrays.asList("Hans123", "Hans", "Me"));
        assertEquals(Arrays.asList("Hans123", "Hans"), this.names.complete("hans", NONE, NONE, "Me"::equals, 0L));
        assertEquals("Hans123", complete("han"));
        assertNull(complete("m"));
        assertEquals(Arrays.asList("Friend1"), this.names.complete("fr", NONE, Arrays.asList("Friend1"), "Me"::equals, 0L));
    }

    @Test
    void whoIsKickedForBeingOfflineIsNoLongerInTheParty() {
        KnownNames names = new KnownNames();
        names.setParty(Arrays.asList("Hans", "Klaus", "Peter", "Fritz"));
        names.offer("Kicked [MVP++] Hans because they were offline.", 0L);
        assertFalse(names.isInParty("Hans"));
        names.offer("Kicked [VIP] Klaus, Peter because they were offline.", 0L);
        assertFalse(names.isInParty("Klaus"));
        assertFalse(names.isInParty("Peter"));
        names.offer("Party > [VIP] Writer: Kicked Fritz because they were offline.", 0L);
        assertTrue(names.isInParty("Fritz"));
    }

    @Test
    void theListTakesThePlaceOfWhoWasKnownBefore() {
        KnownNames names = new KnownNames();
        names.setParty(Arrays.asList("Gone", "Hans"));
        names.offer("-----------------------------------------------------", 0L);
        names.offer("Party Members (4)", 0L);
        names.offer("", 0L);
        names.offer("Party Leader: [MVP+] Hans \u25CF", 0L);
        names.offer("Party Moderators: [VIP] Klaus \u25CF", 0L);
        names.offer("Party Members: Peter \u25CF [VIP+] Fritz \u25CF", 0L);
        assertFalse(names.isInParty("Gone"));
        for (String name : new String[]{"Hans", "Klaus", "Peter", "Fritz"}) {
            assertTrue(names.isInParty(name), name);
        }
        names.offer("Party > [VIP] Hans: Party Members (1)", 0L);
        assertTrue(names.isInParty("Klaus"));
    }

    private boolean isLedByOther() {
        return this.names.isLedByOther("Me"::equals);
    }

    @Test
    void whoLeadsThePartyIsFollowed() {
        assertFalse(isLedByOther(), "no party");
        this.names.offer("You have joined [MVP+] Hans's party!", 0L);
        assertTrue(isLedByOther());
        this.names.offer("The party was transferred to [VIP+] Me because [MVP+] Hans left", 0L);
        assertFalse(isLedByOther());
        this.names.offer("[VIP+] Me has promoted [MVP+] Peter to Party Moderator", 0L);
        assertFalse(isLedByOther());
        this.names.offer("[VIP+] Me has promoted [MVP+] Peter to Party Leader", 0L);
        assertTrue(isLedByOther());
        this.names.offer("The party was transferred to [VIP+] Me by [MVP+] Peter", 0L);
        assertFalse(isLedByOther());
        this.names.offer("Party Leader, [MVP++] Klaus, summoned you to their server.", 0L);
        assertTrue(isLedByOther());
        this.names.offer("You left the party.", 0L);
        assertFalse(isLedByOther());
    }

    @Test
    void theListTellsWhoLeads() {
        this.names.offer("Party Members (2)\nParty Leader: [MVP++] Hans \u25CF\nParty Members: [VIP+] Me \u25CF", 0L);
        assertTrue(isLedByOther());
        this.names.offer("Party Members (2)\nParty Leader: [VIP+] Me \u25CF\nParty Members: [MVP++] Hans \u25CF", 0L);
        assertFalse(isLedByOther());

        this.names.setParty(Arrays.asList("Hans", "Me"));
        assertTrue(isLedByOther());
        this.names.setParty(Arrays.asList("Me", "Hans"));
        assertFalse(isLedByOther());
        this.names.setParty(Arrays.asList("Hans", "Me"));
        this.names.setParty(NONE);
        assertFalse(isLedByOther());
    }

    @Test
    void aRefusedCommandTellsThatSomebodyElseLeads() {
        this.names.offer("Party > [VIP] Hans: Only the party leader can warp you into a game!", 0L);
        assertFalse(isLedByOther());
        this.names.offer("Only the party leader can warp you into a game! Have them click an NPC or /party leave", 0L);
        assertTrue(isLedByOther());
        this.names.offer("The party was disbanded because all invites expired and the party was empty.", 0L);
        assertFalse(isLedByOther());
    }

    @Test
    void thePartyIsKnownInAnyCase() {
        KnownNames names = new KnownNames();
        names.setParty(Arrays.asList("Hans"));
        assertTrue(names.isInParty("hans"));
        assertFalse(names.isInParty("Klaus"));
    }
}
