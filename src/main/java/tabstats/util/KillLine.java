package tabstats.util;

import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * A SkyWars or Duels line about somebody dying: "Hans was killed by Klaus.", "Hans took the L to
 * Klaus.", "Hans fell into the void." What it says is up to the killer's cosmetics, so only its
 * shape is read: the victim first, the killer last.
 *
 * <p>Other lines can have that shape too. Read it only while a game is being played.
 */
final class KillLine {
    private static final Pattern SHAPE = Pattern.compile(
            "^(?:\\[[^\\]]*\\] )?(\\w{1,16}) (?!(?:\\([^)]*\\) )?(?:has |have |joined|left|scored|gifted|found|reconnected|disconnected\\.))(?:.*\\W)?(\\w+)[.!]?$");
    /** Words a server message starts with where a name would be. */
    private static final Pattern NOT_A_NAME = Pattern.compile("^(?:You|Your|The|Winners?|Party|Guild|Friend)$");

    final String victim;
    /** The last word: the killer, or just a word when nobody killed the victim. */
    final String lastWord;

    private KillLine(String victim, String lastWord) {
        this.victim = victim;
        this.lastWord = lastWord;
    }

    /** @return the line taken apart, or null when it does not have the shape */
    static KillLine parse(String text) {
        /* ": " and ">" are somebody writing; an assist ends in a name that is not the killer's. */
        if (text.contains(": ") || text.indexOf('>') >= 0 || text.contains("assist")) {
            return null;
        }

        Matcher matcher = SHAPE.matcher(text);
        if (!matcher.matches() || NOT_A_NAME.matcher(matcher.group(1)).matches()) {
            return null;
        }
        return new KillLine(matcher.group(1), matcher.group(2));
    }
}
