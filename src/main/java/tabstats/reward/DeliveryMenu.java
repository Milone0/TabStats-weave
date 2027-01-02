package tabstats.reward;

import tabstats.config.HypixelRank;
import tabstats.util.ChatColor;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * What the menu of the Delivery Man has to offer. Told by what the items say, not by where they
 * are, so that a menu that is laid out differently one day gets no blind clicks.
 */
final class DeliveryMenu {
    static final String TITLE = "The Delivery Man";
    /** The seconds only when there is nothing else. */
    private static final Pattern CHECK_BACK = Pattern.compile("check back in ((?:\\d+[dhm] ?)*\\d+[dhm]|\\d+s)");

    /** Only what is not picked up yet says so. */
    private static final Pattern REQUIRES = Pattern.compile("requires ([a-z]+\\+*)");

    private final List<Item> items = new ArrayList<>();

    private static final class Item {
        private final int slot;
        private final String name;
        /** The name and all lines below it. */
        private final String text;

        private Item(int slot, String name, String text) {
            this.slot = slot;
            this.name = name;
            this.text = text;
        }

        private boolean isClaimed() {
            return this.text.contains("you have claimed") && (!this.text.contains("token") || this.text.contains("no tokens"));
        }

        private boolean isDaily() {
            return this.name.contains("daily reward");
        }

        /** The website's cards. All the menu does is write the link into the chat. */
        private boolean isCards() {
            return isDaily() && this.text.contains("click")
                    && (this.text.contains("link") || this.text.contains("website") || this.text.contains("token"));
        }

        /** Handed out by a click: the daily experience and coins ("claim"), and the monthly dust of each rank ("loot"). */
        private boolean isDelivery() {
            return this.text.contains("click") && (this.text.contains("claim") || this.text.contains("loot")) && !isCards()
                    && !this.text.contains("link")
                    && !this.text.contains("survey") && !this.text.contains("social media");
        }

        /** A rank that is not known here is one the player does not have. */
        private boolean isFor(HypixelRank rank) {
            Matcher requires = REQUIRES.matcher(this.text);
            if (!requires.find()) {
                return true;
            }
            HypixelRank required = HypixelRank.ofLabel(requires.group(1));
            return required != null && rank.includes(required);
        }
    }

    void add(int slot, String name, List<String> lore) {
        this.items.add(new Item(slot, plain(name), plain(name + " " + String.join(" ", lore))));
    }

    private static String plain(String text) {
        return ChatColor.stripColor(text).replaceAll("\\s+", " ").trim().toLowerCase(Locale.ROOT);
    }

    /** For the recording. */
    String describe() {
        StringBuilder text = new StringBuilder();
        this.items.forEach(item -> text.append(item.slot).append(": ").append(item.text).append('\n'));
        return text.toString();
    }

    /** The items come a moment after the menu itself. */
    boolean isEmpty() {
        return this.items.isEmpty();
    }

    /**
     * @param clicked slots to leave out
     * @param rank the player's, as the server closes the menu on a click on what needs a higher one
     * @return the slot of a delivery to pick up, or -1
     */
    int delivery(Set<Integer> clicked, HypixelRank rank) {
        for (Item item : this.items) {
            if (item.isDelivery() && !clicked.contains(item.slot) && item.isFor(rank)) {
                return item.slot;
            }
        }
        return -1;
    }

    /** @return the slot that gives the link to the cards, or -1 */
    int cards() {
        for (Item item : this.items) {
            if (item.isCards()) {
                return item.slot;
            }
        }
        return -1;
    }

    /** Whether an item is still to come: the one for the cards says so at first, without its name. */
    boolean isLoading() {
        return this.items.stream().anyMatch(item -> item.text.startsWith("loading"));
    }

    /** Whether the menu says itself that every daily reward was claimed, and there is no token for more. */
    boolean isDailyClaimed() {
        return this.items.stream().anyMatch(Item::isDaily)
                && this.items.stream().filter(Item::isDaily).allMatch(Item::isClaimed);
    }

    /** When the daily rewards come back, e.g. {@code 15h 31m}; empty when the menu does not say. */
    String nextDaily() {
        for (Item item : this.items) {
            Matcher in = CHECK_BACK.matcher(item.text);
            if (item.isDaily() && in.find()) {
                return in.group(1);
            }
        }
        return "";
    }
}
