package tabstats.shout;

import tabstats.util.ChatColor;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Turns tab list content into text a player is allowed to send, and cuts it into chat messages.
 *
 * <p>Two limits shape everything here. A 1.8.9 client sends at most 100 characters per message,
 * and a player may not send the section sign at all - the server kicks for it - so colours are
 * dropped. Anything outside plain ASCII goes too, the star glyphs among it, since Hypixel filters
 * a good part of it anyway.
 */
public final class ShoutText {
    /** What a 1.8.9 client sends at most in one chat message. */
    public static final int MAX_MESSAGE_LENGTH = 100;

    private static final Pattern NUMBER = Pattern.compile("-?\\d+(?:\\.\\d+)?");
    private static final Pattern WHITESPACE = Pattern.compile("\\s+");

    /** The gap in front of a stat, {@code " FKDR:3.45"} - and not one inside a value of several words. */
    private static final Pattern STAT_AHEAD = Pattern.compile(" [A-Z_]+:");

    private static final String PLAYER_SEPARATOR = " | ";

    private ShoutText() {
    }

    /** Colours and anything that is not printable ASCII removed, whitespace collapsed. */
    public static String plain(String formatted) {
        String stripped = ChatColor.stripColor(formatted);
        if (stripped == null) {
            return "";
        }

        StringBuilder out = new StringBuilder(stripped.length());
        for (int i = 0; i < stripped.length(); i++) {
            char c = stripped.charAt(i);
            if (c == ChatColor.COLOR_CHAR) {
                /* A stray section sign the colour pattern did not match, plus its code. */
                i++;
                continue;
            }
            out.append(c >= 0x20 && c < 0x7F ? c : ' ');
        }

        return WHITESPACE.matcher(out).replaceAll(" ").trim();
    }

    /** The first number in a plain value - "412" in "412", "3.45" in "3.45" - or null. */
    public static Double number(String plain) {
        if (plain == null) {
            return null;
        }

        Matcher matcher = NUMBER.matcher(plain);
        if (!matcher.find()) {
            return null;
        }

        try {
            return Double.parseDouble(matcher.group());
        } catch (NumberFormatException ex) {
            return null;
        }
    }

    /**
     * One player as one chat message, {@code "Red: Hans STAR:412 FKDR:3.45"}, cut short when it
     * would not fit.
     *
     * @param team the team label, or null for a player without a team
     */
    public static String line(String team, String player, int limit) {
        String head = team == null ? "" : team + ": ";
        return head + cut(player, limit - head.length());
    }

    /**
     * One team's players packed into as few chat messages as possible: {@code "Red: Hans STAR:412 FKDR:3.45 | Klaus ..."}.
     * Everything goes into one message while it fits; the rest continues in further messages that
     * repeat the team label. A single player too long for a message on their own is cut short.
     *
     * @param team  the team label, or null for players without a team
     * @param limit the most characters one message may have
     */
    public static List<String> pack(String team, List<String> players, int limit) {
        List<String> messages = new ArrayList<>();
        if (players == null || players.isEmpty()) {
            return messages;
        }

        String head = team == null ? "" : team + ": ";
        StringBuilder current = new StringBuilder();
        for (String player : players) {
            String entry = cut(player, limit - head.length());
            if (current.length() > 0 && current.length() + PLAYER_SEPARATOR.length() + entry.length() <= limit) {
                current.append(PLAYER_SEPARATOR).append(entry);
                continue;
            }

            if (current.length() > 0) {
                messages.add(current.toString());
            }
            current.setLength(0);
            current.append(head).append(entry);
        }

        messages.add(current.toString());
        return messages;
    }

    /**
     * Joins consecutive messages with {@code separator} for as long as they fit into one, for
     * when only very few messages may be sent at all.
     */
    public static List<String> merge(List<String> messages, String separator, int limit) {
        List<String> merged = new ArrayList<>();
        StringBuilder current = new StringBuilder();
        for (String message : messages) {
            if (current.length() > 0 && current.length() + separator.length() + message.length() <= limit) {
                current.append(separator).append(message);
                continue;
            }

            if (current.length() > 0) {
                merged.add(current.toString());
            }
            current.setLength(0);
            current.append(cut(message, limit));
        }

        if (current.length() > 0) {
            merged.add(current.toString());
        }
        return merged;
    }

    /**
     * Shortened by whole stats: half a number would read as another number, {@code WINS:12} for
     * 1234. Only a text without a gap to cut at is cut in the middle.
     */
    private static String cut(String text, int limit) {
        if (text == null || limit <= 0) {
            return "";
        }
        if (text.length() <= limit) {
            return text;
        }

        int lastGap = -1;
        for (int gap = text.lastIndexOf(' ', limit); gap > 0; gap = text.lastIndexOf(' ', gap - 1)) {
            if (STAT_AHEAD.matcher(text).region(gap, text.length()).lookingAt()) {
                return text.substring(0, gap).trim();
            }
            lastGap = Math.max(lastGap, gap);
        }
        return text.substring(0, lastGap > 0 ? lastGap : limit).trim();
    }
}
