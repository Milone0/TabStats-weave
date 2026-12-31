package tabstats.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class KnownNamesTest {
    private static final Collection<String> NONE = Collections.emptyList();
    private final KnownNames names = new KnownNames();

    private String complete(String typed) {
        return complete(typed, 0L);
    }

    private String complete(String typed, long now) {
        return this.names.complete(typed, NONE, NONE, "Me"::equals, now);
    }

    @Test
    void whoJustWroteOrInvitedComesFirstForAWhile() {
        this.names.setParty(Arrays.asList("HansParty", "Me"));
        assertEquals("HansParty", complete("hans"));
        this.names.offer("From [MVP++] Hans_1: hey", 0L);
        assertEquals("Hans_1", complete("hans"));
        this.names.offer("-----------------------------\n[VIP] HansInvite has invited you to join their party!\n"
                + "You have 60 seconds to accept. Click here to join!\n-----------------------------", 1L);
        assertEquals("HansInvite", complete("HANS", 1L));
        this.names.offer("From Hans_1: again", 2L);
        assertEquals("Hans_1", complete("hans", 2L));
        assertEquals("HansParty", complete("hans", 2L + KnownNames.CONTACT_MS));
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
    void nothingIsOfferedForAFullNameOrTheOwn() {
        this.names.setParty(Arrays.asList("Hans123", "Hans", "Me"));
        assertNull(complete("hans"));
        assertEquals("Hans123", complete("han"));
        assertNull(complete("m"));
        assertEquals("Friend1", this.names.complete("fr", NONE, Arrays.asList("Friend1"), "Me"::equals, 0L));
    }
}
