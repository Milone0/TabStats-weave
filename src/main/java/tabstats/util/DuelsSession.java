package tabstats.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Counts the player's own Duels results, all modes together. Some modes respawn the player, so a
 * death ends nothing here. Leaving a duel against one opponent loses it, as there is no way back. A team
 * may go on without the player, and they may rejoin, so a team duel left counts as neither won nor lost.
 */
final class DuelsSession extends SessionStats {
    private static final String WINNER = "WINNER!";
    private static final String REJOINED = " has rejoined.";
    private static final Pattern LAST_WORD = Pattern.compile("(\\w+)\\W*$");
    /** Shown some seconds after a duel, but not after every one. The only line that tells how a team duel ended. */
    private static final Pattern WINSTREAK = Pattern.compile("^Your Overall Winstreak: ([\\d,]+) -> ([\\d,]+)\\b.*$");
    /** The title at the end of a team duel. */
    private static final Pattern TEAM_WINS = Pattern.compile("^(RED|BLUE) WINS!$");

    /** Heads the banner at the end of every duel: "Bridge Duel - 05:34". */
    private static final Pattern ENDED = Pattern.compile("^.+ - \\d+:\\d\\d$");

    /** Whether this is a duel against one opponent that has not ended yet, as far as was seen. */
    private boolean forfeitable;

    DuelsSession(long now, Sink history) {
        super(Gamemodes.DUELS, now, history);
    }

    @Override
    boolean losesByLeaving() {
        return isPlaying() && this.forfeitable;
    }

    @Override
    public void lookAway() {
        this.forfeitable = false;
    }

    @Override
    public void offer(String line, String ownName, long now) {
        if (offerBar(line, now)) {
            return;
        }

        String text = clean(line);
        if (text.startsWith("Opponent") && inBanner(now)) {
            /* "Opponent: [MVP+] Hans", the start banner. "Opponents: Hans, Klaus" in a team duel */
            startGame();
            this.forfeitable = text.startsWith("Opponent:");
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
                takeBackLeftLoss();
                startGame();
                this.forfeitable = false;
            }
            return;
        }

        if (inBanner(now) && ENDED.matcher(text).matches()) {
            // The result follows, but should it not be understood, leaving after it is no loss
            this.forfeitable = false;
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

    /** Comes with the end of every duel, but after the line with the winner if there is one. */
    @Override
    public void offerTitle(String title, String ownPrefix, long now) {
        if (!isPlaying()) {
            return;
        }

        String text = clean(title);
        Matcher team = TEAM_WINS.matcher(text);
        if (team.matches()) {
            this.forfeitable = false;
            // Any other colour is that of a rank or of a spectator, and tells nothing
            char own = lastColor(ownPrefix);
            if (own == 'c' || own == '9') {
                finish((own == 'c') == team.group(1).equals("RED"), now);
            }
        } else if (text.equals("VICTORY!")) {
            finish(true, now);
        } else if (text.equals("DEFEAT!")) {
            finish(false, now);
        }
    }

    /** The colour a name after the prefix is written in, or 0 when it sets none. */
    private static char lastColor(String prefix) {
        for (int i = prefix == null ? -1 : prefix.length() - 2; i >= 0; i--) {
            char code = Character.toLowerCase(prefix.charAt(i + 1));
            if (prefix.charAt(i) == ChatColor.COLOR_CHAR && "0123456789abcdef".indexOf(code) >= 0) {
                return code;
            }
        }
        return 0;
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
