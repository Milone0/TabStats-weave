package tabstats.util;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The player's own results in one gamemode since Minecraft was started or the last reset, for
 * {@code /bw session}, {@code /sw session} and {@code /duels session}. Each one is also passed on to
 * the gamemode's {@link GameHistory}, which a reset leaves alone.
 *
 * <p>Counted from the game's chat lines rather than from the stats API: Bordic, the default source,
 * is up to a day old, and would show nothing of what was just played. What the lines look like is
 * up to the gamemode, and so to the subclass.
 *
 * <p>Fed every chat line of a server of that gamemode, in order, on the client thread.
 */
public abstract class SessionStats {
    /** Is told every result as it is counted, and when that was. A negative count takes back results of that time. */
    interface Sink {
        void add(GameResult result, int count, long now);
    }

    private static final class Counted {
        private final GameResult result;
        private final long at;

        private Counted(GameResult result, long at) {
            this.result = result;
            this.at = at;
        }
    }

    private static final Pattern NICKED = Pattern.compile("^You are now nicked as (\\w+)!$");
    private static final Pattern PRIVATE_GAME = Pattern.compile("^\\w+ has enabled private game modifiers!$");
    /** A banner arrives in one burst; one still open after this long has lost its closing bar. */
    static final long BANNER_MS = 3_000L;

    private static final List<SessionStats> ALL = createAll(System.currentTimeMillis());

    /** The nick the player was seen taking, or null. */
    private static String nick;

    private final String gamemode;
    private final Sink history;
    private final GameCounts counts = new GameCounts();
    /** What the game being played, or the last one, has brought so far, and when: a game may go on past midnight. */
    private final List<Counted> game = new ArrayList<>();
    private long startedAt;
    /** What {@link GameState} said when it was last looked at. */
    private int worldId;
    private int leaves;

    /** Whether the player is in a game whose result is still open. */
    private boolean playing;
    /** Whether the player is out for good, so that leaving now is a loss. */
    private boolean out;

    /** The loss counted for leaving, until the next game starts. */
    private Counted leftLoss;

    /** Whether Hypixel leaves this game out of the player's stats. */
    private boolean unrated;

    /** When the last bar of a banner was seen. */
    private long barAt = Long.MIN_VALUE / 2;

    SessionStats(String gamemode, long now, Sink history) {
        this.gamemode = gamemode;
        this.startedAt = now;
        this.history = history;
    }

    private static List<SessionStats> createAll(long now) {
        return Collections.unmodifiableList(Arrays.asList(
                new BedwarsSession(now, saved(Gamemodes.BEDWARS)),
                new SkywarsSession(now, saved(Gamemodes.SKYWARS)),
                new DuelsSession(now, saved(Gamemodes.DUELS))));
    }

    private static Sink saved(String gamemode) {
        return (result, count, now) -> GameHistory.of(gamemode).add(account(), result, count, now);
    }

    public static List<SessionStats> all() {
        return ALL;
    }

    /** The session of a gamemode, or null when none is counted for it. */
    public static SessionStats of(String gamemode) {
        for (SessionStats session : ALL) {
            if (session.gamemode.equals(gamemode)) {
                return session;
            }
        }
        return null;
    }

    /**
     * @param line    a chat line, with its colour codes
     * @param ownName the player's real name
     */
    public abstract void offer(String line, String ownName, long now);

    /**
     * @param title     a title shown in the middle of the screen, with its colour codes
     * @param ownPrefix what the tab list puts in front of the player's own name, or null
     */
    public void offerTitle(String title, String ownPrefix, long now) {
    }

    /** The world changed: what was being read or counted down belongs to the old one. */
    void leaveWorld() {
    }

    /** The UUID of the account in use: unlike the name, neither a nick nor a rename changes it. */
    public static String account() {
        return Minecraft.getMinecraft().getSession().getPlayerID();
    }

    /** Counts from zero again. A game being played goes on, and its result counts for the new session. */
    public void reset(long now) {
        this.startedAt = now;
        this.counts.clear();
    }

    /**
     * Notices that the game was left, or the world changed. Call every tick and before every line: a
     * command may ask for the session, or reset it, before the next line.
     */
    public void follow(GameState state, long now) {
        if (state.getLeaves() != this.leaves) {
            this.leaves = state.getLeaves();
            leave(now);
        }
        if (state.getWorldId() != this.worldId) {
            this.worldId = state.getWorldId();
            this.unrated = false;
            leaveWorld();
            if (!this.playing) {
                // What takes a game back comes in the same world: later it would be about one that was not recognised
                this.game.clear();
            }
        }
    }

    /** Whether giving up the game now is a loss. */
    boolean losesByLeaving() {
        return this.out;
    }

    /** The mod is off, so the end of a game may go unseen. */
    public void lookAway() {
    }

    /** The game is given up, which may be a loss: its result will not be seen any more. */
    public void leave(long now) {
        if (losesByLeaving()) {
            finish(false, now);
            // Nothing in there if the game does not count
            this.leftLoss = this.game.isEmpty() ? null : this.game.get(this.game.size() - 1);
        }
        this.playing = false;
        this.game.clear();
    }

    /** The player came back into the game they had left, so its result is open again or was a win after all. */
    void takeBackLeftLoss() {
        if (this.leftLoss != null) {
            takeBack(this.leftLoss);
            this.leftLoss = null;
        }
    }

    /** Follows /nick, since a nicked player's lines name the nick. Offer lines from anywhere on Hypixel. */
    public static void offerNick(String line) {
        String text = clean(line);
        Matcher nicked = NICKED.matcher(text);
        if (nicked.matches()) {
            nick = nicked.group(1);
        } else if (text.startsWith("Your nick has been reset")) {
            nick = null;
        }
    }

    /** Counts one result, which also shows that a game is being played. */
    void count(GameResult result, long now) {
        if (this.unrated) {
            return;
        }
        play();
        this.counts.add(result, 1);
        this.game.add(new Counted(result, now));
        this.history.add(result, 1, now);
    }

    /** A new game has begun, whatever became of the last one. */
    void startGame() {
        this.leftLoss = null;
        this.out = false;
        this.playing = false;
        play();
    }

    private void play() {
        if (!this.playing) {
            this.playing = true;
            this.game.clear();
        }
    }

    boolean isPlaying() {
        return this.playing;
    }

    void setOut() {
        this.out = true;
    }

    /** Whether the player died for good in a game whose result is still open. */
    public boolean isOut() {
        return this.out;
    }

    void finish(boolean won, long now) {
        count(won ? GameResult.WIN : GameResult.LOSS, now);
        this.playing = false;
        this.out = false;
    }

    /** Takes back what the last game brought, because it does not count for the player's stats. */
    void undoGame() {
        for (Counted counted : this.game) {
            takeBack(counted);
        }
        this.game.clear();
        this.playing = false;
        this.out = false;
    }

    private void takeBack(Counted counted) {
        /* A reset since then has cleared it from the session already. */
        if (this.counts.get(counted.result) > 0) {
            this.counts.add(counted.result, -1);
        }
        this.history.add(counted.result, -1, counted.at);
    }

    /**
     * Notices a game that does not count for the player's stats, right at its start: a duel in the own
     * party, or a private game with modifiers. A private game without them says nothing, except in Duels.
     */
    boolean offerUnrated(String text) {
        if (!text.equals("No stats will be affected in this round!") && !PRIVATE_GAME.matcher(text).matches()) {
            return false;
        }
        undoGame();
        this.unrated = true;
        return true;
    }

    /** Whether a name is that of the player at the keyboard, nick included. False outside a world. */
    public static boolean isSelf(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        return name != null && mc.thePlayer != null && isOwn(name, mc.thePlayer.getName());
    }

    /** The same for an entry of the tab list, which for a nicked player may not have their real UUID. */
    public static boolean isSelf(GameProfile profile) {
        Minecraft mc = Minecraft.getMinecraft();
        return mc.thePlayer != null && mc.thePlayer.getUniqueID().equals(profile.getId()) || isSelf(profile.getName());
    }

    /** Whether a name is the player's own: the real one, or the nick they were seen taking. */
    static boolean isOwn(String name, String ownName) {
        return name.equalsIgnoreCase(ownName) || name.equalsIgnoreCase(nick);
    }

    static boolean namesOwn(String text, String ownName) {
        for (String word : text.split("\\W+")) {
            if (isOwn(word, ownName)) {
                return true;
            }
        }
        return false;
    }

    /** Whether the line is a banner's bar; those after it are then {@link #inBanner}. */
    boolean offerBar(String line, long now) {
        if (!ChatNameParser.isBannerBar(line)) {
            return false;
        }
        this.barAt = now;
        return true;
    }

    boolean inBanner(long now) {
        return now - this.barAt <= BANNER_MS;
    }

    static String clean(String line) {
        String stripped = ChatColor.stripColor(line);
        return stripped == null ? "" : stripped.trim();
    }

    /** How long the session has been going: "45m", "2h 5m". */
    public String duration(long now) {
        long minutes = Math.max(0L, now - this.startedAt) / 60_000L;
        return minutes < 60L ? minutes + "m" : (minutes / 60L) + "h " + (minutes % 60L) + "m";
    }

    public GameCounts getCounts() {
        return this.counts;
    }
}
