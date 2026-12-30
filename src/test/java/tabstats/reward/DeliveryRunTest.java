package tabstats.reward;

import org.junit.jupiter.api.Test;
import tabstats.config.HypixelRank;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.TreeMap;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DeliveryRunTest {
    private static final long TICK = 50L;
    private static final int MONTHLY = 20;
    private static final int LOCKED = 21;
    private static final int CARDS = 31;
    private static final int DAILY = 33;

    /** The menu with its items as Hypixel words them, but for the colours. From the game log of 2026-12-30. */
    private static final class FakeGame implements DeliveryRun.Game {
        final TreeMap<Integer, List<String>> items = new TreeMap<>();
        final List<Integer> clicks = new ArrayList<>();
        boolean open = true;

        FakeGame() {
            this.items.put(MONTHLY, Arrays.asList("\u00a7aMystery Dust Delivery", "Your FREE monthly 25 Mystery Dust", "for December has arrived!", "Requires MVP", "CLICK TO LOOT!"));
            this.items.put(LOCKED, Arrays.asList("\u00a7cMystery Dust Delivery", "\u00a77You already picked up this delivery,", "\u00a77come back later!"));
            this.items.put(29, Arrays.asList("\u00a7cSurvey", "\u00a77There isn't a survey available right", "\u00a77now!"));
            this.items.put(30, Arrays.asList("\u00a76Social Media Rewards", "\u00a77Click to view all available Social Media", "\u00a77Rewards!"));
            this.items.put(CARDS, Arrays.asList("\u00a7aDaily Reward", "", "\u00a77Daily rewards for visiting our", "\u00a77website including: \u00a76Coins",
                    "", "\u00a7eClick here to get the link in chat!"));
            this.items.put(32, Arrays.asList("\u00a76Website Link", "\u00a77You have linked your account to the", "\u00a77forums."));
            this.items.put(DAILY, Arrays.asList("\u00a7aDaily Reward", "\u00a77Free 2,200 Network Experience", "\u00a77and 3,000 Arcade Coins!", "",
                    "\u00a7eClick here to claim!"));
        }

        @Override
        public DeliveryMenu menu() {
            if (!this.open) {
                return null;
            }
            DeliveryMenu menu = new DeliveryMenu();
            this.items.forEach((slot, lines) -> menu.add(slot, lines.get(0), lines.subList(1, lines.size())));
            return menu;
        }

        @Override
        public void click(int slot) {
            this.clicks.add(slot);
        }
    }

    private final FakeGame game = new FakeGame();
    private HypixelRank rank = HypixelRank.MVP;
    private long now = 1_000_000L;
    private DeliveryRun run = new DeliveryRun(this.game, this.rank, this.now);

    private void openAgain() {
        this.game.open = true;
        this.run = new DeliveryRun(this.game, this.rank, this.now);
    }

    private void claimAll() {
        this.game.items.put(MONTHLY, this.game.items.get(LOCKED));
        this.game.items.put(CARDS, Arrays.asList("Daily Reward", "You have claimed this reward and have no", "tokens!", "Check back in 15h 31m 0s!"));
        this.game.items.put(DAILY, Arrays.asList("Daily Reward", "You have claimed this reward recently!", "Check back in 15h 31m 0s!"));
        this.game.items.put(40, Arrays.asList("Hardware Survey", "Complete the Hardware Survey to provide", "Click to complete the Hardware Survey!"));
    }

    private void pass(long ms) {
        for (long end = this.now + ms; this.now < end; ) {
            this.now += TICK;
            this.run.tick(this.now);
        }
    }

    private void untilCards() {
        for (int i = 0; i < 1_000 && this.run.getState() != DeliveryRun.State.LINK; i++) {
            pass(TICK);
        }
        assertEquals(DeliveryRun.State.LINK, this.run.getState());
    }

    @Test
    void everythingIsPickedUpInOrderAndTheTokensAreUsedUpWhileTheMenuIsOpen() {
        untilCards();
        this.run.onLink(this.now);
        assertEquals(DeliveryRun.State.CARDS, this.run.getState());
        pass(40_000L);
        this.run.onCards(true, this.now);
        untilCards();
        pass(DeliveryRun.ANSWER_MS + 2 * TICK);

        assertEquals(DeliveryRun.State.DONE, this.run.getState());
        assertEquals(Arrays.asList(MONTHLY, DAILY, CARDS, CARDS), this.game.clicks);
        assertTrue(this.game.open, "it is the player's to close");
        assertFalse(this.run.wasAllClaimed());
    }

    @Test
    void theFirstLinkIsAskedForTwice() {
        untilCards();
        pass(DeliveryRun.ANSWER_MS + 2 * TICK);
        untilCards();
        assertEquals(Arrays.asList(MONTHLY, DAILY, CARDS, CARDS), this.game.clicks);
        pass(DeliveryRun.ANSWER_MS + 2 * TICK);
        assertEquals(DeliveryRun.State.DONE, this.run.getState());
    }

    @Test
    void closingTheMenuStopsItAnytime() {
        pass(500L);
        this.game.open = false;
        pass(TICK);
        assertEquals(DeliveryRun.State.STOPPED, this.run.getState());

        openAgain();
        while (this.game.clicks.isEmpty()) {
            pass(TICK);
        }
        assertTrue(this.run.hasClickedDelivery());
        this.game.open = false;
        pass(5_000L);
        assertEquals(DeliveryRun.State.STOPPED, this.run.getState());
        assertEquals(Collections.singletonList(MONTHLY), this.game.clicks);
    }

    /** The server closes the menu on a click on one of a higher rank. */
    @Test
    void onlyWhatTheRankGetsIsClicked() {
        List<String> monthly = this.game.items.get(MONTHLY);
        String[] required = {"", "Requires VIP", "Requires VIP+", "Requires MVP", "Requires MVP+", "Requires Something New"};
        for (int i = 0; i < required.length; i++) {
            List<String> lines = new ArrayList<>(monthly);
            lines.set(3, required[i]);
            this.game.items.put(20 + i, lines);
        }

        int[] expected = {1, 2, 3, 4, 5, 5};
        for (HypixelRank each : HypixelRank.values()) {
            this.game.clicks.clear();
            this.rank = each;
            openAgain();
            untilCards();
            List<Integer> clicks = new ArrayList<>();
            for (int i = 0; i < expected[each.ordinal()]; i++) {
                clicks.add(20 + i);
            }
            clicks.addAll(Arrays.asList(DAILY, CARDS));
            assertEquals(clicks, this.game.clicks, each.getLabel());
        }
    }

    @Test
    void aClickThatWasLostIsMadeUpForTheNextTime() {
        untilCards();
        openAgain();
        untilCards();
        assertEquals(Arrays.asList(MONTHLY, DAILY, CARDS, MONTHLY, DAILY, CARDS), this.game.clicks);
    }

    @Test
    void theCardsAreToldApartWhileTokensAreLeft() {
        claimAll();
        this.game.items.put(CARDS, Arrays.asList("Daily Reward", "You have claimed this reward but have 2", "tokens!", "Click to use a token!"));
        untilCards();
        assertEquals(Collections.singletonList(CARDS), this.game.clicks);
    }

    @Test
    void tokensThatAreLeftAreNotCalledClaimed() {
        claimAll();
        this.game.items.put(CARDS, Arrays.asList("Daily Reward", "You have claimed this reward but have 2", "tokens!"));
        pass(4_000L);
        assertFalse(this.run.wasAllClaimed());
    }

    @Test
    void closingTheMenuEndsTheWaitForACardToo() {
        untilCards();
        this.run.onLink(this.now);
        this.game.open = false;
        pass(TICK);
        assertEquals(DeliveryRun.State.STOPPED, this.run.getState());
        this.run.onCards(true, this.now);
        assertEquals(DeliveryRun.State.STOPPED, this.run.getState());
    }

    @Test
    void aMenuThatStaysEmptyIsNotWaitedForForever() {
        this.game.items.clear();
        pass(DeliveryRun.ANSWER_MS + 2_000L);
        assertEquals(DeliveryRun.State.STOPPED, this.run.getState());
    }

    @Test
    void anItemThatComesLateIsStillClicked() {
        List<String> cards = this.game.items.remove(CARDS);
        while (this.game.clicks.size() < 2) {
            pass(TICK);
        }
        pass(DeliveryRun.CLICK_PAUSE_MS + 2 * TICK);
        this.game.items.put(CARDS, cards);
        untilCards();
    }

    @Test
    void aCardThatCouldNotBePickedEndsIt() {
        untilCards();
        this.run.onLink(this.now);
        this.run.onCards(false, this.now);
        assertEquals(DeliveryRun.State.STOPPED, this.run.getState());
    }

    @Test
    void whenAllIsClaimedNothingIsClickedAndThePlayerIsTold() {
        claimAll();
        pass(4_000L);
        assertEquals(DeliveryRun.State.DONE, this.run.getState());
        assertEquals(Collections.emptyList(), this.game.clicks);
        assertFalse(this.run.hasClickedDelivery());
        assertTrue(this.run.wasAllClaimed());
        assertEquals("15h 31m", this.run.getNextRewards());
    }

    /** As on 2026-12-30: all claimed but what needs a rank the player does not have. */
    @Test
    void ranksThePlayerLacksDoNotKeepItFromBeingAllClaimed() {
        List<String> monthly = this.game.items.get(MONTHLY);
        claimAll();
        this.game.items.put(MONTHLY, monthly);
        this.rank = HypixelRank.VIP_PLUS;
        openAgain();
        pass(4_000L);
        assertEquals(Collections.emptyList(), this.game.clicks);
        assertTrue(this.run.wasAllClaimed());
    }

    @Test
    void aMenuThatDoesNotSaySoIsNotCalledClaimed() {
        claimAll();
        this.game.items.put(CARDS, Arrays.asList("Daily Reward", "Something new"));
        pass(4_000L);
        assertEquals(DeliveryRun.State.DONE, this.run.getState());
        assertFalse(this.run.wasAllClaimed());
    }

    @Test
    void itEndsEvenIfTheTokensNeverDo() {
        for (int i = 0; i < DeliveryRun.MAX_CARDS; i++) {
            untilCards();
            this.run.onLink(this.now);
            this.run.onCards(true, this.now);
        }
        pass(5_000L);
        assertEquals(DeliveryRun.State.DONE, this.run.getState());
    }
}
