package tabstats.util;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Pulls player names out of Hypixel chat lines.
 *
 * In a pre-game lobby Hypixel hides who is in the lobby: the tab list and the player entities
 * carry no usable identity, so the only moment a name becomes known is when that player writes
 * something. That, and only that, counts as a reveal: a join line names a player too but is
 * deliberately ignored, and party, guild and private messages are rejected because their
 * sender need not be in this lobby. The other line reported here only retires a name again:
 * a quit line drops one. Dropping all of them at the start of a game is {@link SummaryBanner}'s
 * job, since it takes more than one line to tell.
 */
public final class ChatNameParser {
    /** Rank tags, guild tags, SkyWars levels - anything the server wraps in brackets. */
    private static final Pattern BRACKET_GROUP = Pattern.compile("\\[[^\\]]*\\]");
    /**
     * A name right behind a rank, whatever comes before: a Duels title ("Sumo Rookie IV [MVP+] Hans"),
     * or a Bed Wars star in other brackets than the usual ones.
     */
    private static final Pattern RANKED_NAME =
            Pattern.compile("\\[(?:VIP|MVP|YOUTUBE)\\+{0,2}\\] (\\w+)(?: \\[[^\\]]*\\])?$");
    /** "* From [MVP+] Hans": a private message in the wording of some other mod. */
    private static final Pattern PRIVATE = Pattern.compile("\\b(?:From|To) \\[");
    private static final Pattern QUIT_LINE = Pattern.compile("^(.+?) has quit!$");
    /** The bar Hypixel draws above and below a banner - a game summary, a challenge, and so on. */
    private static final Pattern SEPARATOR_LINE = Pattern.compile("^\u25AC{8,}$");
    /**
     * Single words that end up in front of a colon in server messages, never a player. This list
     * is what keeps a line like "Store: store.hypixel.net" from being looked up as a name: the
     * colour of the colon cannot tell the two apart, since Hypixel writes a rankless player as
     * "\u00A77Name\u00A77: message".
     */
    private static final Set<String> NON_PLAYER_LABELS = new HashSet<>(Arrays.asList(
            "store", "shop", "sale", "error", "warning", "note", "tip", "tips", "reward", "rewards",
            "info", "help", "alert", "news", "discord", "website", "forums", "link", "www", "http",
            "https", "hypixel", "map", "mode", "time", "team", "winner", "winners", "loser", "losers",
            "mvp", "vip", "youtube", "admin", "mod", "helper", "you", "click", "reason", "protip",
            "version", "server", "lobby", "game", "games", "mission", "objective", "quest", "event",
            "score", "scores", "kills", "deaths", "damage", "bed", "beds", "final", "coins", "exp",
            "level", "levels", "rank", "guild", "party", "friend", "friends", "cooldown", "challenge",
            "watchdog", "staff", "ban", "punishment", "next", "status", "players", "player", "target",
            "scoreboard", "stats", "usage", "locraw", "online", "opponent", "opponents"
    ));

    private ChatNameParser() {
    }

    /**
     * @param formattedMessage the chat line as the server sent it, color codes included
     * @return what the line says about the lobby, or null when it says nothing
     */
    public static Reveal parse(String formattedMessage) {
        if (isBannerBar(formattedMessage)) {
            return null;
        }


        if (formattedMessage == null) {
            return null;
        }

        String stripped = ChatColor.stripColor(formattedMessage);
        if (stripped == null) {
            return null;
        }

        stripped = stripped.trim();
        if (stripped.isEmpty()) {
            return null;
        }

        /* "[NPC] Dave: ..." is an NPC talking - looking the name up would find some real "Dave". */
        if (stripped.startsWith("[NPC]")) {
            return null;
        }

        Matcher quit = QUIT_LINE.matcher(stripped);
        if (quit.matches()) {
            String name = extractName(quit.group(1));
            return name == null ? null : new Reveal(Kind.HIDE, name, null);
        }

        int colonIndex = stripped.indexOf(": ");
        if (colonIndex <= 0) {
            return null;
        }

        String prefix = stripped.substring(0, colonIndex);
        /* "Party > ", "Guild > ", "Co-op > ", "From ", "To " - senders that need not be in this lobby. */
        if (prefix.indexOf('>') >= 0 || prefix.startsWith("From ") || prefix.startsWith("To ")) {
            return null;
        }

        /*
         * Everything in front of the colon has to collapse to a single username - one token, no
         * server label - which is what extractName enforces. Only a rank vouches for a name with
         * more in front of it.
         */
        String name = extractName(prefix);
        if (name == null) {
            Matcher ranked = RANKED_NAME.matcher(prefix);
            if (ranked.find() && !PRIVATE.matcher(prefix).find()) {
                name = extractName(ranked.group(1));
            }
        }
        return name == null ? null : new Reveal(Kind.REVEAL, name, stripped.substring(colonIndex + 2));
    }

    /** Strips bracketed tags off a name segment and accepts what is left only if it is a lone username. */
    private static String extractName(String segment) {
        if (segment == null) {
            return null;
        }

        String cleaned = BRACKET_GROUP.matcher(segment).replaceAll(" ").trim();
        if (cleaned.isEmpty()) {
            return null;
        }

        String[] tokens = cleaned.split("\\s+");
        if (tokens.length != 1) {
            return null;
        }

        String token = tokens[0];
        if (!PlayerNames.isValid(token)) {
            return null;
        }

        if (NON_PLAYER_LABELS.contains(token.toLowerCase(Locale.ROOT))) {
            return null;
        }

        return token;
    }

    /** Whether the line is the {@code ▬▬▬…} bar above or below a banner. */
    public static boolean isBannerBar(String formattedMessage) {
        String stripped = ChatColor.stripColor(formattedMessage);
        return stripped != null && SEPARATOR_LINE.matcher(stripped.replaceAll("\\s+", "")).matches();
    }

    public enum Kind {
        /** The player wrote something: show them. */
        REVEAL,
        /** The player left the lobby: drop that one name again. */
        HIDE
    }

    public static final class Reveal {
        private final Kind kind;
        private final String name;
        private final String message;

        private Reveal(Kind kind, String name, String message) {
            this.kind = kind;
            this.name = name;
            this.message = message;
        }

        public Kind getKind() {
            return this.kind;
        }

        /** The name the line names. */
        public String getName() {
            return this.name;
        }

        /** What the player wrote, without colour codes; null when they left. */
        public String getMessage() {
            return this.message;
        }
    }
}
