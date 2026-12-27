package tabstats.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Counts the player's own Duels results, all modes together. Some modes respawn the player, so a
 * death ends nothing here, and a game left before its end counts as neither won nor lost.
 */
final class DuelsSession extends SessionStats {
    private static final String WINNER = "WINNER!";
    private static final String REJOINED = " has rejoined.";
    private static final Pattern LAST_WORD = Pattern.compile("(\\w+)\\W*$");
    /** Shown some seconds after a duel. The only line that tells how a team duel ended. */
    private static final Pattern WINSTREAK = Pattern.compile("^Your Overall Winstreak: ([\\d,]+) -> ([\\d,]+)\\b.*$");

    DuelsSession(long now, Sink history) {
        super(Gamemodes.DUELS, now, history);
    }

    @Override
    public void offer(String line, String ownName, long now) {
        if (offerBar(line, now)) {
            return;
        }

        String text = clean(line);
        if (text.startsWith("Opponent") && inBanner(now)) {
            /* "Opponent: [MVP+] Hans", the start banner */
            startGame();
            return;
        }

        /* "... you /duel'ed your opponent!", "... you dueled someone in your party!", "... this is a private game!" */
        if (text.startsWith("Your stats did not change because ")) {
            undoGame();
            return;
        }

        if (offerUnrated(text)) {
            return;
        }

        if (!isPlaying()) {
            /* The start banner does not come again */
            if (text.endsWith(REJOINED) && isOwn(text.substring(0, text.length() - REJOINED.length()), ownName)) {
                startGame();
            }
            return;
        }

        Matcher winstreak = WINSTREAK.matcher(text);
        if (winstreak.matches()) {
            finish(number(winstreak.group(2)) > number(winstreak.group(1)), now);
            return;
        }

        if (text.contains(": ")) {
            return;
        }

        int winner = text.indexOf(WINNER);
        String lower = text.toLowerCase(Locale.ROOT);
        if (winner >= 0) {
            offerWinnerLine(text, text.substring(0, winner), ownName, now);
        } else if (lower.startsWith("you won! ")) {
            finish(true, now);
        } else if (lower.startsWith("you lost! ")) {
            finish(false, now);
        } else {
            offerKill(KillLine.parse(text), ownName, now);
        }
    }

    private static long number(String digits) {
        return Long.parseLong(digits.replace(",", ""));
    }

    /**
     * "[MVP+] Me WINNER!  Klaus" or "[MVP+] Me   Klaus WINNER!": the player's name is always in front, and the
     * word follows the winner's. A team duel has no such line.
     */
    private void offerWinnerLine(String text, String before, String ownName, long now) {
        Matcher winner = LAST_WORD.matcher(before);
        if (winner.find() && namesOwn(text, ownName)) {
            finish(isOwn(winner.group(1), ownName), now);
        }
    }

    private void offerKill(KillLine kill, String ownName, long now) {
        if (kill == null) {
            return;
        }
        if (isOwn(kill.victim, ownName)) {
            count(GameResult.DEATH, now);
        } else if (isOwn(kill.killer, ownName)) {
            count(GameResult.KILL, now);
        }
    }
}
