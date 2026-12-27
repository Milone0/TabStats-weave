package tabstats.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A SkyWars or Duels line about somebody dying: "Hans was killed by Klaus.", "Hans took the L to
 * Klaus.", "Hans fell into the void." What it says is up to the killer's cosmetics, so only its
 * shape is read: the victim first, the killer last. In Duels more may follow the killer: "... by Klaus and
 * Peter.", who only helped, "... by Klaus into the void", "... by Klaus using Katana."
 *
 * <p>Other lines can have that shape too. Read it only while a game is being played.
 */
final class KillLine {
    private static final Pattern SHAPE = Pattern.compile(
            "^(?:\\[[^\\]]*\\] )?(\\w{1,16}) (?!(?:\\([^)]*\\) )?(?:has |have |joined|left|scored|gifted|found|reconnected|disconnected\\.))(?:.*\\W)?(\\w+)[.!]?$");
    private static final Pattern WEAPON = Pattern.compile(" using .+$");
    private static final Pattern BY = Pattern.compile(" by (\\w+)(?: and \\w+)?(?: into the void)?[.!]?$");
    /** Quake Duels, the one line known with the killer in front: "Klaus consumed Hans". */
    private static final Pattern KILLER_FIRST = Pattern.compile("^(\\w{1,16}) consumed (\\w{1,16})$");
    /** Words a server message starts with where a name would be. */
    private static final Pattern NOT_A_NAME = Pattern.compile("^(?:You|Your|The|Winners?|Party|Guild|Friend)$");

    final String victim;
    /** The killer, or just the last word when nobody killed the victim. */
    final String killer;

    private KillLine(String victim, String killer) {
        this.victim = victim;
        this.killer = killer;
    }

    /** @return the line taken apart, or null when it does not have the shape */
    static KillLine parse(String line) {
        /* A Duels cosmetic writes everything backwards: ".sualK yb dellik saw snaH" */
        String text = line.startsWith(".") ? new StringBuilder(line).reverse().toString() : line;
        /* ": " and ">" are somebody writing; an assist ends in a name that is not the killer's. */
        if (text.contains(": ") || text.indexOf('>') >= 0 || text.contains("assist")) {
            return null;
        }

        Matcher killerFirst = KILLER_FIRST.matcher(text);
        if (killerFirst.matches()) {
            return new KillLine(killerFirst.group(2), killerFirst.group(1));
        }

        String fight = WEAPON.matcher(text).replaceFirst("");
        Matcher matcher = SHAPE.matcher(fight);
        if (!matcher.matches() || NOT_A_NAME.matcher(matcher.group(1)).matches()) {
            return null;
        }
        Matcher by = BY.matcher(fight);
        return new KillLine(matcher.group(1), by.find() ? by.group(1) : matcher.group(2));
    }
}
