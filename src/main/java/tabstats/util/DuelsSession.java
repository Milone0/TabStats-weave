package tabstats.util;

import java.util.Locale;

/**
 * Counts the player's own Duels results, all modes together. Some modes respawn the player, so a
 * death ends nothing here, and a game left before its end counts as neither won nor lost.
 */
final class DuelsSession extends SessionStats {
    private static final String WINNER = "WINNER!";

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
            startGame(now);
            return;
        }

        if (text.startsWith("Your stats did not change because you /duel")) {
            undoGame(now);
            return;
        }

        if (!isPlaying() || text.contains(": ")) {
            return;
        }

        int winner = text.indexOf(WINNER);
        String lower = text.toLowerCase(Locale.ROOT);
        if (winner >= 0) {
            offerWinnerLine(text.substring(0, winner), text.substring(winner + WINNER.length()), ownName, now);
        } else if (lower.startsWith("you won! ")) {
            finish(true, now);
        } else if (lower.startsWith("you lost! ")) {
            finish(false, now);
        } else {
            offerKill(KillLine.parse(text), ownName, now);
        }
    }

    /**
     * "[MVP+] Hans WINNER!  Klaus", the winner in front. What a team game writes there is not known:
     * without the player's name in the expected place, the "YOU WON!" that follows decides. "You died!" does
     * not: the team may still win.
     */
    private void offerWinnerLine(String before, String after, String ownName, long now) {
        if (before.trim().isEmpty()) {
            return;
        }
        if (namesOwn(before, ownName)) {
            finish(true, now);
        } else if (namesOwn(after, ownName)) {
            finish(false, now);
        }
    }

    private void offerKill(KillLine kill, String ownName, long now) {
        if (kill == null) {
            return;
        }
        if (isOwn(kill.victim, ownName)) {
            count(GameResult.DEATH, now);
        } else if (isOwn(kill.lastWord, ownName)) {
            count(GameResult.KILL, now);
        }
    }
}
