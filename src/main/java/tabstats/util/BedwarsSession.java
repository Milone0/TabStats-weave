package tabstats.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Counts the player's own Bed Wars results. */
final class BedwarsSession extends SessionStats {
    private static final String FINAL_KILL = "FINAL KILL!";
    private static final String BED_DESTRUCTION = "BED DESTRUCTION > ";
    /** The victim opens a kill line: "Hans was killed by Klaus.", "Hans's ..." */
    private static final Pattern VICTIM = Pattern.compile("^(\\w+)[' ]");
    /**
     * A kill, by its colours: the victim in their team's colour, then gray text, then the killer in
     * theirs. What the text says is up to the killer's cosmetics. Matched without the §r codes.
     */
    private static final Pattern KILL =
            Pattern.compile("^(?:§[0-9a-fk-o])+(\\w+)(?:'s)?\\s*§7.*§[0-9a-f](\\w+)");
    /** Follows every death that is not final, whatever killed the player; counts down to 1. */
    private static final Pattern RESPAWN = Pattern.compile("^You will respawn in (\\d+) seconds?!$");

    /** The seconds the running respawn countdown last showed, 0 when none is running. */
    private int respawnIn;

    /** Whether a banner headed "Bed Wars" is being read, and since when. */
    private boolean bedWarsBanner;
    private long bannerSince;
    private boolean ownNameInBanner;

    BedwarsSession(long now, Sink history) {
        super(Gamemodes.BEDWARS, now, history);
    }

    @Override
    void leaveWorld() {
        this.bedWarsBanner = false;
        this.respawnIn = 0;
    }

    @Override
    public void offer(String line, String ownName, long now) {
        if (ChatNameParser.isBannerBar(line)) {
            /*
             * Opening or closing, the heading decides what follows. Counting the bars in pairs
             * would leave everything after a single one inside out.
             */
            this.bedWarsBanner = false;
            return;
        }

        String text = clean(line);
        /* Somebody writing in chat: "Hans: Klaus was killed by Peter. FINAL KILL!" */
        if (text.isEmpty() || text.contains(": ")) {
            return;
        }

        if (text.endsWith(FINAL_KILL)) {
            offerFinalKill(text, ownName, now);
        } else if (text.startsWith(BED_DESTRUCTION)) {
            offerBed(text.substring(BED_DESTRUCTION.length()), ownName, now);
        } else if (text.startsWith("Bed Wars") || inBedWarsBanner(now)) {
            offerBannerLine(text, ownName, now);
        } else if (!offerRespawn(text, now)) {
            offerKill(line, ownName, now);
        }
    }

    /** A death shows as the start of a countdown: the first line of one, or a number that went up again. */
    private boolean offerRespawn(String text, long now) {
        if (text.startsWith("You have respawned")) {
            this.respawnIn = 0;
            return true;
        }

        Matcher respawn = RESPAWN.matcher(text);
        if (!respawn.matches()) {
            return false;
        }

        int seconds = Integer.parseInt(respawn.group(1));
        if (this.respawnIn == 0 || seconds > this.respawnIn) {
            count(GameResult.DEATH, now);
        }
        this.respawnIn = seconds;
        return true;
    }

    private void offerKill(String line, String ownName, long now) {
        Matcher kill = KILL.matcher(line.replace("§r", "").trim());
        if (kill.find() && !isOwn(kill.group(1), ownName) && isOwn(kill.group(2), ownName)) {
            count(GameResult.KILL, now);
        }
    }

    private void offerFinalKill(String text, String ownName, long now) {
        Matcher victim = VICTIM.matcher(text);
        if (victim.find() && isOwn(victim.group(1), ownName)) {
            count(GameResult.FINAL_DEATH, now);
            setOut();
        } else if (namesOwn(text, ownName)) {
            count(GameResult.FINAL_KILL, now);
        }
    }

    private void offerBed(String text, String ownName, long now) {
        if (text.startsWith("Your ")) {
            count(GameResult.BED_LOST, now);
        } else if (namesOwn(text, ownName)) {
            count(GameResult.BED_BROKEN, now);
        }
    }

    private boolean inBedWarsBanner(long now) {
        return this.bedWarsBanner && now - this.bannerSince <= BANNER_MS;
    }

    /**
     * Start and end of a game are both a banner headed "Bed Wars". The one at the end names the
     * winning team's players above the line of the "1st Killer".
     */
    private void offerBannerLine(String text, String ownName, long now) {
        if (text.startsWith("Bed Wars")) {
            this.bedWarsBanner = true;
            this.bannerSince = now;
            this.ownNameInBanner = false;
        } else if (text.startsWith("1st Killer")) {
            this.bedWarsBanner = false;
            /* A spectator sees the summary as well, and has not lost anything. */
            if (this.ownNameInBanner || isPlaying()) {
                finish(this.ownNameInBanner, now);
            }
        } else if (namesOwn(text, ownName)) {
            this.ownNameInBanner = true;
        } else if (text.toLowerCase(Locale.ROOT).startsWith("protect your bed")) {
            startGame(now);
        }
    }
}
