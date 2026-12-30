package tabstats.reward;

import tabstats.config.HypixelRank;

import java.util.HashSet;
import java.util.Set;

/**
 * Goes through the menu of the Delivery Man while the player has it open: picks up every delivery
 * the player's rank gets, then asks for the link to the website's cards. {@link AutoClaim} picks the card and says here how that
 * went; with the menu still open, the next token is used. It is over as soon as the menu is closed.
 *
 * <p>Client thread, one {@link #tick} per client tick.
 */
final class DeliveryRun {
    /** The menu in the game; the tests have one of their own. */
    interface Game {
        /** The open menu of the Delivery Man, or null. */
        DeliveryMenu menu();

        void click(int slot);
    }

    enum State {
        MENU, LINK, CARDS,
        /** There is nothing left in the menu. */
        DONE,
        /** The menu was closed, or something went wrong. */
        STOPPED
    }

    static final long ANSWER_MS = 6_000L;
    /** The items of a menu come one by one, and a click changes some of them. */
    static final long CLICK_PAUSE_MS = 1_000L;
    /** The video in front of the cards included. */
    static final long CARDS_MS = 700_000L;
    /** More than anyone has tokens for, in case the end is never noticed. */
    static final int MAX_CARDS = 30;

    private final Game game;
    private final HypixelRank rank;
    private final Set<Integer> clicked = new HashSet<>();
    private State state = State.MENU;
    private long since;
    private long nextClick;
    /** Whether the last look at the menu found nothing to click. It takes two, as it may just be changing. */
    private boolean foundNothing;
    private int cards;
    private boolean picked;
    private boolean linkMissed;
    private String menuText = "";
    private boolean allClaimed;
    private String nextRewards = "";

    DeliveryRun(Game game, HypixelRank rank, long now) {
        this.game = game;
        this.rank = rank;
        this.since = now;
        this.nextClick = now + CLICK_PAUSE_MS;
    }

    private void enter(State state, long now) {
        this.state = state;
        this.since = now;
    }

    State getState() {
        return this.state;
    }

    boolean isOver() {
        return this.state == State.DONE || this.state == State.STOPPED;
    }

    /** Whether a delivery was clicked by the run itself. */
    boolean hasClickedDelivery() {
        return !this.clicked.isEmpty();
    }

    /** What the menu said at the first look; empty when it was closed before. */
    String getMenuText() {
        return this.menuText;
    }

    /** Whether there was nothing left for the player from the start, as the menu says that all was claimed. */
    boolean wasAllClaimed() {
        return this.allClaimed;
    }

    /** When the next rewards come, if {@link #wasAllClaimed}; empty when the menu does not say. */
    String getNextRewards() {
        return this.nextRewards;
    }

    void tick(long now) {
        if (isOver()) {
            return;
        }
        DeliveryMenu menu = this.game.menu();
        if (menu == null) {
            enter(State.STOPPED, now);
            return;
        }

        switch (this.state) {
            case MENU:
                followMenu(menu, now);
                break;
            case LINK:
                if (now - this.since > ANSWER_MS) {
                    if (this.picked || this.linkMissed) {
                        // Nothing comes of the click, so there is no token left
                        enter(State.DONE, now);
                    } else {
                        // The click may just have been lost
                        this.linkMissed = true;
                        enter(State.MENU, now);
                    }
                }
                break;
            default:
                if (now - this.since > CARDS_MS) {
                    enter(State.STOPPED, now);
                }
                break;
        }
    }

    private void followMenu(DeliveryMenu menu, long now) {
        if (now < this.nextClick) {
            return;
        }
        if (menu.isEmpty()) {
            if (now - this.nextClick > ANSWER_MS) {
                enter(State.STOPPED, now);
            }
            return;
        }
        if (this.menuText.isEmpty()) {
            this.menuText = menu.toString();
        }

        int delivery = menu.delivery(this.clicked, this.rank);
        if (delivery >= 0) {
            this.clicked.add(delivery);
            click(delivery, now);
            return;
        }

        int link = this.cards >= MAX_CARDS ? -1 : menu.cards();
        if (link >= 0) {
            this.cards++;
            click(link, now);
            enter(State.LINK, now);
            return;
        }
        if (this.foundNothing) {
            this.allClaimed = !hasClickedDelivery() && this.cards == 0 && menu.isDailyClaimed();
            this.nextRewards = menu.nextDaily();
            enter(State.DONE, now);
        } else {
            this.foundNothing = true;
            this.nextClick = now + CLICK_PAUSE_MS;
        }
    }

    private void click(int slot, long now) {
        this.foundNothing = false;
        this.nextClick = now + CLICK_PAUSE_MS;
        this.game.click(slot);
    }

    /** The link to the cards is in the chat, and they are being picked from. */
    void onLink(long now) {
        if (this.state == State.LINK) {
            enter(State.CARDS, now);
        }
    }

    /** @param claimed whether a card was picked; if not, the menu would only give the same link again */
    void onCards(boolean claimed, long now) {
        if (this.state == State.CARDS) {
            this.picked |= claimed;
            this.nextClick = now + CLICK_PAUSE_MS;
            enter(claimed ? State.MENU : State.STOPPED, now);
        }
    }
}
