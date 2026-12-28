package tabstats.util;

import java.util.Locale;

/** Counts the player's own SkyWars results: one life a game, so the first death is the only one. Nor is there a way back. */
final class SkywarsSession extends SessionStats {
    /** Whether the banner being read named the player as a winner. */
    private boolean won;

    SkywarsSession(long now, Sink history) {
        super(Gamemodes.SKYWARS, now, history);
    }

    @Override
    void leaveWorld() {
        this.won = false;
    }

    @Override
    public void offer(String line, String ownName, long now) {
        if (offerBar(line, now)) {
            this.won = false;
            return;
        }

        String text = clean(line);
        if (offerUnrated(text)) {
            return;
        }
        if (isStart(text)) {
            startGame();
            return;
        }

        /* "Winners - [MVP+] Hans, Klaus", then "1st Killer - Hans - 5" */
        if (inBanner(now)) {
            if (text.startsWith("Winner")) {
                this.won |= namesOwn(text, ownName);
                // Should no killer be named after it, leaving is still no loss
                mayBeOver();
                return;
            }
            if (text.startsWith("1st Killer")) {
                /* A spectator sees the summary as well, and has not lost anything. */
                if (isPlaying()) {
                    finish(this.won, now);
                }
                return;
            }
        }

        if (!isPlaying()) {
            return;
        }

        /* Duels writes it in capitals */
        if (text.toLowerCase(Locale.ROOT).startsWith("you won! ")) {
            finish(true, now);
        } else if (text.startsWith("You died! ")) {
            die(now);
        } else {
            KillLine kill = KillLine.parse(text);
            if (kill == null) {
                return;
            }
            if (isOwn(kill.victim, ownName)) {
                die(now);
            } else if (isOwn(kill.killer, ownName)) {
                count(GameResult.KILL, now);
            }
        }
    }

    /** @param text a chat line without its colour codes */
    static boolean isStart(String text) {
        return text.equals("Cages opened! FIGHT!");
    }

    /** The team can still win. */
    private void die(long now) {
        if (!isOut()) {
            count(GameResult.DEATH, now);
            setOut();
        }
    }
}
