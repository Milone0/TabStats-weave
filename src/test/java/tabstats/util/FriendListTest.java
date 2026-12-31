package tabstats.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FriendListTest {
    private static final long START = 1_000_000L;
    private final FriendList friends = new FriendList();

    @BeforeEach
    void account() {
        this.friends.followAccount("a");
    }

    private static String page(int page, int pages, String... names) {
        StringBuilder text = new StringBuilder("-----------------------------------------------------\n                           "
                + (page > 1 ? "<< " : "") + "Friends (Page " + page + " of " + pages + ")" + (page < pages ? " >>" : ""));
        for (String name : names) {
            text.append('\n').append(name).append(name.startsWith("Off") ? " is currently offline" : " is in a Bed Wars Game");
        }
        return text + "\n-----------------------------------------------------";
    }

    @Test
    void asksPageByPageAndHidesTheAnswers() {
        assertEquals("/friend list 1", this.friends.request(START));
        assertNull(this.friends.request(START + 1_000L));
        assertTrue(this.friends.handleChatMessage(page(1, 2, "Flinker_Falke", "EVF007"), START));
        assertEquals("/friend list 2", this.friends.request(START + FriendList.BETWEEN_PAGES_MS));
        assertFalse(this.friends.handleChatMessage("[VIP] Hans: Friends (Page 2 of 2)", START));
        assertTrue(this.friends.handleChatMessage(page(2, 2, "hanfay"), START));
        assertNull(this.friends.request(START + 100_000L));
        assertEquals(Arrays.asList("Flinker_Falke", "EVF007", "hanfay"), new ArrayList<>(this.friends.getNames()));
    }

    @Test
    void stopsAtTheFirstFriendWhoIsOffline() {
        this.friends.request(START);
        assertTrue(this.friends.handleChatMessage(page(1, 3, "Hans", "Offline1"), START));
        assertEquals(Arrays.asList("Hans"), new ArrayList<>(this.friends.getNames()));
        assertNull(this.friends.request(START + 100_000L));
    }

    @Test
    void aLaterPageThePlayerLooksAtDoesNotEndIt() {
        assertFalse(this.friends.handleChatMessage(page(3, 3, "Offline1"), START));
        assertEquals("/friend list 1", this.friends.request(START));
    }

    @Test
    void followsWhoComesAndGoes() {
        assertFalse(this.friends.handleChatMessage("Friend > Neostrat joined.", START));
        assertTrue(this.friends.getNames().contains("Neostrat"));
        assertFalse(this.friends.handleChatMessage("Friend > Neostrat left.", START));
        assertTrue(this.friends.getNames().isEmpty());
    }

    @Test
    void aListThePlayerAsksForIsShownAndReadAsWell() {
        this.friends.request(START);
        this.friends.handleSentMessage("/f list", START);
        assertFalse(this.friends.handleChatMessage(page(1, 1, "Hans"), START));
        assertTrue(this.friends.getNames().contains("Hans"));
    }

    @Test
    void triesAgainAfterAPauseAndGivesUpInTheEnd() {
        assertEquals("/friend list 1", this.friends.request(START));
        long now = START + FriendList.TIMEOUT_MS;
        assertEquals("/friend list 1", this.friends.request(now));
        assertNull(this.friends.request(now + FriendList.TIMEOUT_MS));
        for (int i = FriendList.ATTEMPTS_IN_A_ROW; i < FriendList.MAX_ATTEMPTS; i++) {
            now += FriendList.PAUSE_MS;
            assertEquals("/friend list 1", this.friends.request(now));
        }
        assertNull(this.friends.request(now + FriendList.PAUSE_MS));
        assertNull(this.friends.request(now + 9 * FriendList.PAUSE_MS));
    }

    @Test
    void onlyThePageTheModAskedForIsHidden() {
        this.friends.handleSentMessage("/fl 5", START);
        assertNull(this.friends.request(START + 1_000L), "the player's answer comes first");
        this.friends.request(START + FriendList.TYPED_MS);
        assertFalse(this.friends.handleChatMessage(page(5, 6, "Hans"), START + FriendList.TYPED_MS));
        assertTrue(this.friends.handleChatMessage(page(1, 6, "Peter"), START + FriendList.TYPED_MS));
    }

    @Test
    void otherFriendCommandsDoNotShowIt() {
        this.friends.request(START);
        this.friends.handleSentMessage("/f add Hans", START);
        assertTrue(this.friends.handleChatMessage(page(1, 1, "Peter"), START));
    }

    @Test
    void isAskedAgainAfterAReset() {
        this.friends.request(START);
        this.friends.handleChatMessage(page(1, 1, "Hans"), START);
        this.friends.reset();
        assertTrue(this.friends.getNames().isEmpty());
        assertEquals("/friend list 1", this.friends.request(START + 1L));
    }

    @Test
    void followsNewFriendsAndOtherAccounts() {
        assertFalse(this.friends.handleChatMessage("You are now friends with [VIP] r_ib", START));
        assertTrue(this.friends.getNames().contains("r_ib"));
        this.friends.followAccount("b");
        assertTrue(this.friends.getNames().isEmpty());
        assertEquals("/friend list 1", this.friends.request(START));
    }
}
