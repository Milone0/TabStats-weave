package tabstats.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PartyTrackerTest {
    private static final String DIVIDER = "§9§m-----------------------------------------------------";

    /** Remembers what a request was answered with. */
    private static final class Answer implements PartyTracker.Callback {
        private int calls;
        private List<String> members;
        private String error;

        @Override
        public void onParty(List<String> members, String error) {
            this.calls++;
            this.members = new ArrayList<>(members);
            this.error = error;
        }
    }

    @BeforeEach
    void finishWhateverAnEarlierTestLeftOpen() {
        PartyTracker.handleChatMessage("You are not currently in a party.");
    }

    @Test
    void readsLeaderModeratorsAndMembers() {
        Answer answer = new Answer();
        assertTrue(PartyTracker.expect(answer));

        assertTrue(PartyTracker.handleChatMessage(DIVIDER));
        assertTrue(PartyTracker.handleChatMessage("§6Party Members (4)"));
        assertTrue(PartyTracker.handleChatMessage(""));
        assertTrue(PartyTracker.handleChatMessage("§eParty Leader: §b[MVP§c+§b] Hans §a●"));
        assertTrue(PartyTracker.handleChatMessage("Party Moderators: Klaus ●"));
        assertTrue(PartyTracker.handleChatMessage("Party Members: [VIP] Fritz ● Otto_2 ●"));
        assertEquals(0, answer.calls, "the closing divider is what ends the list");

        assertTrue(PartyTracker.handleChatMessage(DIVIDER));
        assertEquals(1, answer.calls);
        assertNull(answer.error);
        assertEquals(Arrays.asList("Hans", "Klaus", "Fritz", "Otto_2"), answer.members);
    }

    @Test
    void whateverItWasAskedForTheAnswerIsThePartyKnownFromThenOn() {
        KnownNames.get().setParty(Arrays.asList("Gone", "Hans"));
        PartyTracker.expect(new Answer());
        PartyTracker.handleChatMessage(DIVIDER);
        PartyTracker.handleChatMessage("Party Leader: Hans \u25CF");
        PartyTracker.handleChatMessage("Party Members: Klaus \u25CF");
        PartyTracker.handleChatMessage(DIVIDER);
        assertFalse(KnownNames.get().isInParty("Gone"));
        assertTrue(KnownNames.get().isInParty("Hans"));
        assertTrue(KnownNames.get().isInParty("Klaus"));

        PartyTracker.expect(new Answer());
        PartyTracker.handleChatMessage("You are not currently in a party.");
        assertFalse(KnownNames.get().isInParty("Hans"));
    }

    @Test
    void anAnswerThePlayerAskedForAsWellIsShown() {
        Answer answer = new Answer();
        PartyTracker.expect(answer);
        PartyTracker.handleSentMessage("/p list");
        assertFalse(PartyTracker.handleChatMessage(DIVIDER));
        assertFalse(PartyTracker.handleChatMessage("Party Leader: Hans"));
        assertFalse(PartyTracker.handleChatMessage(DIVIDER));
        assertEquals(Arrays.asList("Hans"), answer.members);

        PartyTracker.expect(new Answer());
        assertTrue(PartyTracker.handleChatMessage(DIVIDER), "the next request is hidden again");
    }

    @Test
    void nothingIsSwallowedWithoutARequest() {
        assertFalse(PartyTracker.handleChatMessage(DIVIDER));
        assertFalse(PartyTracker.handleChatMessage("Party Leader: Hans ●"));
    }

    @Test
    void theAnswerIsOnlySwallowedOnce() {
        Answer answer = new Answer();
        PartyTracker.expect(answer);
        PartyTracker.handleChatMessage(DIVIDER);
        PartyTracker.handleChatMessage("Party Leader: Hans ●");
        PartyTracker.handleChatMessage(DIVIDER);

        assertFalse(PartyTracker.handleChatMessage(DIVIDER));
        assertEquals(1, answer.calls);
    }

    @Test
    void otherChatInBetweenStaysVisible() {
        Answer answer = new Answer();
        PartyTracker.expect(answer);

        assertTrue(PartyTracker.handleChatMessage(DIVIDER));
        assertFalse(PartyTracker.handleChatMessage("§7Hans§7: hello"));
        assertTrue(PartyTracker.handleChatMessage("Party Leader: Klaus ●"));
        assertTrue(PartyTracker.handleChatMessage(DIVIDER));

        assertEquals(Collections.singletonList("Klaus"), answer.members);
    }

    @Test
    void partyChatInBetweenStaysVisible() {
        Answer answer = new Answer();
        PartyTracker.expect(answer);

        assertTrue(PartyTracker.handleChatMessage(DIVIDER));
        assertFalse(PartyTracker.handleChatMessage("§9Party §8> §b[MVP§c+§b] Hans§f: hello"));
        assertFalse(PartyTracker.handleChatMessage("§9Party §8> §7Hans§f: you are not in a party"));
        assertTrue(PartyTracker.handleChatMessage("Party Leader: Klaus ●"));
        assertTrue(PartyTracker.handleChatMessage(DIVIDER));

        assertEquals(Collections.singletonList("Klaus"), answer.members);
    }

    @Test
    void theDividersOfAnotherMessageDoNotEndTheRequest() {
        Answer answer = new Answer();
        PartyTracker.expect(answer);

        PartyTracker.handleChatMessage(DIVIDER);
        assertFalse(PartyTracker.handleChatMessage("§aFritz §ejoined the party."));
        PartyTracker.handleChatMessage(DIVIDER);
        assertEquals(0, answer.calls);

        assertTrue(PartyTracker.handleChatMessage(DIVIDER));
        assertTrue(PartyTracker.handleChatMessage("Party Leader: Hans ●"));
        assertTrue(PartyTracker.handleChatMessage(DIVIDER));
        assertEquals(Collections.singletonList("Hans"), answer.members);
    }

    @Test
    void theDividerBelowNotBeingInAPartyIsSwallowedToo() {
        PartyTracker.expect(new Answer());

        assertTrue(PartyTracker.handleChatMessage(DIVIDER));
        assertTrue(PartyTracker.handleChatMessage("§cYou are not currently in a party."));
        assertTrue(PartyTracker.handleChatMessage(DIVIDER));
        assertFalse(PartyTracker.handleChatMessage(DIVIDER), "only the one that belongs to the answer");
    }

    @Test
    void aLinePrintedByTheCallbackDoesNotUseUpTheClosingDivider() {
        // The chat hands the mod's own lines to the tracker as well, while the callback still runs
        PartyTracker.expect((members, error) -> assertFalse(PartyTracker.handleChatMessage("[TabStats] " + error)));

        assertTrue(PartyTracker.handleChatMessage(DIVIDER));
        assertTrue(PartyTracker.handleChatMessage("§cYou are not currently in a party."));
        assertTrue(PartyTracker.handleChatMessage(DIVIDER));
        assertFalse(PartyTracker.handleChatMessage(DIVIDER));
    }

    @Test
    void notBeingInAPartyIsAnError() {
        Answer answer = new Answer();
        PartyTracker.expect(answer);

        assertTrue(PartyTracker.handleChatMessage("§cYou are not currently in a party."));
        assertEquals(1, answer.calls);
        assertEquals("You are not in a party.", answer.error);
        assertTrue(answer.members.isEmpty());
    }

    @Test
    void aSecondRequestSharesTheFirst() {
        Answer first = new Answer();
        Answer second = new Answer();
        assertTrue(PartyTracker.expect(first));
        assertFalse(PartyTracker.expect(second), "no second /party list while one is on its way");

        PartyTracker.handleChatMessage(DIVIDER);
        PartyTracker.handleChatMessage("Party Leader: Hans ●");
        PartyTracker.handleChatMessage(DIVIDER);

        assertEquals(Collections.singletonList("Hans"), first.members);
        assertEquals(Collections.singletonList("Hans"), second.members);
    }

    @Test
    void aNameIsListedOnceWhateverItsCase() {
        Answer answer = new Answer();
        PartyTracker.expect(answer);

        PartyTracker.handleChatMessage(DIVIDER);
        PartyTracker.handleChatMessage("Party Leader: Hans ●");
        PartyTracker.handleChatMessage("Party Members: hans ● Klaus ●");
        PartyTracker.handleChatMessage(DIVIDER);

        assertEquals(Arrays.asList("Hans", "Klaus"), answer.members);
    }
}
