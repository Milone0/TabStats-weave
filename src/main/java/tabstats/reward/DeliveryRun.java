package tabstats.reward;

import tabstats.config.HypixelRank;

import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/**
 * Goes through the menu of the Delivery Man once the player has opened it: picks up every delivery
 * the player's rank gets, then asks for the link to the website's cards. {@link AutoClaim} picks the card and says here how that
 * went, and the next token is used. The server closes the menu after most clicks; it is opened again until nothing
 * is left, and then closed. It is over as soon as the player closes it.
 *
 * <p>Client thread, one {@link #tick} per client tick.
 */
final class DeliveryRun {
    /** The menu in the game; the tests have one of their own. */
    interface Game {
        /** The open menu of the Delivery Man, or null. */
        DeliveryMenu menu();

        void click(int slot);

        /** Whether it was the server that closed the menu, since the last click. */
        boolean isClosedByServer();

        /** Asks the server for the menu. @return false if the player is busy with another screen */
        boolean open();

        void close();
    }

    enum State {
        MENU, LINK, CARDS,
        /** There is nothing left in the menu. */
        DONE,
        /** The player closed the menu, or something went wrong. */
        STOPPED
    }

    static final long ANSWER_MS = 6_000L;
    /** The items of a menu come one by one, and a click changes some of them. */
    static final long CLICK_PAUSE_MS = 1_000L;
    /** How long the menu has to say that all is claimed, as its items come one by one. */
    static final long CLAIMED_MS = 500L;
    /** The same after a click in it: what was clicked is gone until the server answers, and may come back. */
    static final long CLAIMED_AFTER_CLICK_MS = 2_000L;
    /** The video in front of the cards included. */
    static final long CARDS_MS = 700_000L;
    /** More than anyone has tokens for, in case the end is never noticed. */
    static final int MAX_CARDS = 30;
    /** Clicks in a row for the link to the cards that may go without an answer. */
    private static final int MAX_MISSED_LINKS = 2;

    private final Game game;
    private final HypixelRank rank;
    private final Set<Integer> clicked = new HashSet<>();
    private boolean deliveryClicked;
    /** Whether what was still there after a click got its second one. */
    private boolean clickedAgain;
    private State state = State.MENU;
    private long since;
    private long nextClick;
    /** Whether the last look at the menu found nothing to click. It takes two, as it may just be changing. */
    private boolean foundNothing;
    private int cards;
    private int missedLinks;
    /** Whether something was clicked since the menu came up: only then the server has a reason to close it. */
    private boolean clickedInMenu;
    /** Whether the server has closed the menu. */
    private boolean away;
    private boolean reopening;
    private boolean menuMissing;
    /** Since when the menu says that all is claimed, or -1. */
    private long claimedSince = -1L;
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

    void stop() {
        this.state = State.STOPPED;
    }

    /** Whether the menu did not come back, with something maybe left in it. */
    boolean isMenuMissing() {
        return this.menuMissing;
    }

    /** Whether anything was picked up, or at least clicked. */
    boolean hasClicked() {
        return hasClickedDelivery() || this.cards > 0;
    }

    /** Whether a delivery was clicked by the run itself. */
    boolean hasClickedDelivery() {
        return this.deliveryClicked;
    }

    /** Whether there is nothing left for the player, as the menu says that all was claimed. */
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
        if (menu != null) {
            if (this.away) {
                this.away = false;
                this.reopening = false;
                this.clickedInMenu = false;
                this.claimedSince = -1L;
                this.nextClick = now + CLICK_PAUSE_MS;
            }
        } else if (!this.away) {
            if (!this.clickedInMenu || !this.game.isClosedByServer()) {
                stop();
                return;
            }
            this.away = true;
        }

        switch (this.state) {
            case MENU:
                if (this.away) {
                    reopen(now);
                } else {
                    followMenu(menu, now);
                }
                break;
            case LINK:
                if (now - this.since > ANSWER_MS) {
                    // The click may have been lost, or the menu not have been up to date
                    this.missedLinks++;
                    enter(State.MENU, now);
                }
                break;
            default:
                if (now - this.since > CARDS_MS) {
                    enter(State.STOPPED, now);
                }
                break;
        }
    }

    private void reopen(long now) {
        if (this.reopening) {
            if (now - this.since > ANSWER_MS) {
                this.menuMissing = true;
                stop();
            }
        } else if (now >= this.nextClick) {
            if (this.game.open()) {
                this.reopening = true;
                this.since = now;
            } else {
                stop();
            }
        }
    }

    private void followMenu(DeliveryMenu menu, long now) {
        boolean deliveryLeft = menu.delivery(Collections.emptySet(), this.rank) >= 0;
        if (deliveryLeft || menu.cards() >= 0 || menu.isLoading() || !menu.isDailyClaimed()) {
            this.claimedSince = -1L;
        } else {
            if (this.claimedSince < 0L) {
                this.claimedSince = now;
            }
            if (now - this.claimedSince >= (this.clickedInMenu ? CLAIMED_AFTER_CLICK_MS : CLAIMED_MS)) {
                this.allClaimed = true;
                this.nextRewards = menu.nextDaily();
                enter(State.DONE, now);
                this.game.close();
            }
            return;
        }

        if (now < this.nextClick) {
            return;
        }
        if (menu.isEmpty()) {
            if (now - this.nextClick > ANSWER_MS) {
                enter(State.STOPPED, now);
            }
            return;
        }

        int delivery = menu.delivery(this.clicked, this.rank);
        if (delivery >= 0) {
            this.clicked.add(delivery);
            this.deliveryClicked = true;
            click(delivery, now);
            return;
        }

        int link = this.cards >= MAX_CARDS || this.missedLinks >= MAX_MISSED_LINKS ? -1 : menu.cards();
        if (link >= 0) {
            this.cards++;
            click(link, now);
            enter(State.LINK, now);
            return;
        }

        if (menu.isLoading() && now - this.nextClick <= ANSWER_MS) {
            return;
        }
        if (deliveryLeft && !this.clickedAgain) {
            // The click was lost
            this.clickedAgain = true;
            this.clicked.clear();
            this.nextClick = now + CLICK_PAUSE_MS;
        } else if (this.foundNothing) {
            // The menu stays, for the player to see what is left
            enter(State.DONE, now);
        } else {
            this.foundNothing = true;
            this.nextClick = now + CLICK_PAUSE_MS;
        }
    }

    private void click(int slot, long now) {
        this.foundNothing = false;
        this.clickedInMenu = true;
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
            this.missedLinks = 0;
            this.nextClick = now + CLICK_PAUSE_MS;
            enter(claimed ? State.MENU : State.STOPPED, now);
        }
    }
}
