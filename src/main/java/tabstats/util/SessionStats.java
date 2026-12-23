package tabstats.util;

import net.minecraft.client.Minecraft;

import java.lang.ref.WeakReference;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The player's own Bed Wars results since Minecraft was started or the last reset, for {@code /bw session}.
 *
 * <p>Counted from the game's chat lines rather than from the stats API: Bordic, the default source,
 * is up to a day old, and would show nothing of what was just played.
 *
 * <p>Fed every chat line of a Bed Wars server, in order, on the client thread.
 */
public final class SessionStats {
    private static final SessionStats INSTANCE = new SessionStats(System.currentTimeMillis());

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
    private static final Pattern NICKED = Pattern.compile("^You are now nicked as (\\w+)!$");
    /** A world change this soon after the start banner may be the move into the game itself. */
    private static final long START_GRACE_MS = 10_000L;
    /** A banner arrives in one burst; one still open after this long has lost its closing bar. */
    private static final long BANNER_MS = 3_000L;

    private long startedAt;
    private WeakReference<Object> world = new WeakReference<>(null);
    private String nick;

    private int wins;
    private int losses;
    private int kills;
    private int deaths;
    private int finalKills;
    private int finalDeaths;
    private int bedsBroken;
    private int bedsLost;

    /** Whether the player is in a game whose result is still open, and since when. */
    private boolean playing;
    private long playingSince;
    private boolean finalDied;

    /** The seconds the running respawn countdown last showed, 0 when none is running. */
    private int respawnIn;

    /** Whether a banner headed "Bed Wars" is being read, and since when. */
    private boolean bedWarsBanner;
    private long bannerSince;
    private boolean ownNameInBanner;

    SessionStats(long now) {
        this.startedAt = now;
    }

    public static SessionStats get() {
        return INSTANCE;
    }

    /** Counts from zero again. A game being played goes on, and its result counts for the new session. */
    public void reset(long now) {
        this.startedAt = now;
        this.wins = 0;
        this.losses = 0;
        this.kills = 0;
        this.deaths = 0;
        this.finalKills = 0;
        this.finalDeaths = 0;
        this.bedsBroken = 0;
        this.bedsLost = 0;
    }

    /** Leaving after the final death gives the game up: its result will not be seen any more. */
    public void enterWorld(Object current, long now) {
        if (current == null || current == this.world.get()) {
            return;
        }

        this.world = new WeakReference<>(current);
        this.bedWarsBanner = false;
        this.respawnIn = 0;
        if (this.finalDied) {
            finish(false);
        } else if (now - this.playingSince > START_GRACE_MS) {
            this.playing = false;
        }
    }

    /** Follows /nick, since a nicked player's lines name the nick. Offer lines from anywhere on Hypixel. */
    public void offerNick(String line) {
        String text = clean(line);
        Matcher nicked = NICKED.matcher(text);
        if (nicked.matches()) {
            this.nick = nicked.group(1);
        } else if (text.startsWith("Your nick has been reset")) {
            this.nick = null;
        }
    }

    /**
     * @param line    a chat line, with its colour codes
     * @param ownName the player's real name
     */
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
            this.deaths++;
            play(now);
        }
        this.respawnIn = seconds;
        return true;
    }

    private void offerKill(String line, String ownName, long now) {
        Matcher kill = KILL.matcher(line.replace("§r", "").trim());
        if (kill.find() && !isOwn(kill.group(1), ownName) && isOwn(kill.group(2), ownName)) {
            this.kills++;
            play(now);
        }
    }

    private void offerFinalKill(String text, String ownName, long now) {
        Matcher victim = VICTIM.matcher(text);
        if (victim.find() && isOwn(victim.group(1), ownName)) {
            this.finalDeaths++;
            play(now);
            this.finalDied = true;
        } else if (namesOwn(text, ownName)) {
            this.finalKills++;
            play(now);
        }
    }

    private void offerBed(String text, String ownName, long now) {
        if (text.startsWith("Your ")) {
            this.bedsLost++;
            play(now);
        } else if (namesOwn(text, ownName)) {
            this.bedsBroken++;
            play(now);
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
            if (this.ownNameInBanner || this.playing) {
                finish(this.ownNameInBanner);
            }
        } else if (namesOwn(text, ownName)) {
            this.ownNameInBanner = true;
        } else if (text.toLowerCase(Locale.ROOT).startsWith("protect your bed")) {
            this.finalDied = false;
            this.playing = false;
            play(now);
        }
    }

    private void play(long now) {
        if (!this.playing) {
            this.playing = true;
            this.playingSince = now;
        }
    }

    private void finish(boolean won) {
        if (won) {
            this.wins++;
        } else {
            this.losses++;
        }
        this.playing = false;
        this.finalDied = false;
    }

    /** Whether a name is that of the player at the keyboard, nick included. False outside a world. */
    public static boolean isSelf(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        return name != null && mc.thePlayer != null && INSTANCE.isOwn(name, mc.thePlayer.getName());
    }

    /** Whether a name is the player's own: the real one, or the nick they were seen taking. */
    private boolean isOwn(String name, String ownName) {
        return name.equalsIgnoreCase(ownName) || name.equalsIgnoreCase(this.nick);
    }

    private boolean namesOwn(String text, String ownName) {
        for (String word : text.split("\\W+")) {
            if (isOwn(word, ownName)) {
                return true;
            }
        }
        return false;
    }

    private static String clean(String line) {
        String stripped = ChatColor.stripColor(line);
        return stripped == null ? "" : stripped.trim();
    }

    /** How long the session has been going: "45m", "2h 5m". */
    public String duration(long now) {
        long minutes = Math.max(0L, now - this.startedAt) / 60_000L;
        return minutes < 60L ? minutes + "m" : (minutes / 60L) + "h " + (minutes % 60L) + "m";
    }

    public int getWins() {
        return this.wins;
    }

    public int getLosses() {
        return this.losses;
    }

    /** Kills that were not final, the way Hypixel counts them. */
    public int getKills() {
        return this.kills;
    }

    /** Deaths that were not final. */
    public int getDeaths() {
        return this.deaths;
    }

    public int getFinalKills() {
        return this.finalKills;
    }

    public int getFinalDeaths() {
        return this.finalDeaths;
    }

    public int getBedsBroken() {
        return this.bedsBroken;
    }

    public int getBedsLost() {
        return this.bedsLost;
    }
}
