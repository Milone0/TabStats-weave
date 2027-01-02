package tabstats.util;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import tabstats.config.ModConfig;
import tabstats.recorder.Recorder;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Objects;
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

        /**
         * Remembers a loss for leaving that would be taken back by coming back, also after a restart.
         *
         * @param count 1 for a new one, -1 once it is settled
         * @param at    when the loss was counted
         */
        default void left(int count, long at) {
        }

        /** Settles the loss an earlier run of Minecraft remembered, if any: taken back, or here to stay. */
        default void settleLeft(boolean cameBack) {
        }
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
    /** The account {@link #nick} belongs to, or null before the first one. */
    private static String nickAccount;

    private final String gamemode;
    private final Sink history;
    private final GameCounts counts = new GameCounts();
    /** What the game being played, or the last one, has brought so far, and when: a game may go on past midnight. */
    private final List<Counted> game = new ArrayList<>();
    private long startedAt;
    /** What {@link GameState} said when it was last looked at. */
    private int worldId;
    private int leaves;

    /** The player's team in this world, also once they are out. Null where none was seen. */
    private String team;

    /** Whether the player is in a game whose result is still open. */
    private boolean playing;
    /** Whether the player is out for good, so that leaving now is a loss. */
    private boolean out;
    /** Whether the game is known to go on, so that leaving now is a loss as well. */
    private boolean running;

    /** Whether the loss is counted although the game goes on, so that what it still brings opens no other one. */
    private boolean lost;

    /** The loss counted for leaving, until the next game starts. */
    private Counted leftLoss;
    /** Whether no game was played yet, so that the last one left was in an earlier run of Minecraft. */
    private boolean firstGame = true;

    /** Whether Hypixel leaves this game out of the player's stats. */
    private boolean unrated;
    /** The same for the game that was left, until the next one starts. */
    private boolean leftUnrated;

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
        return new Sink() {
            @Override
            public void add(GameResult result, int count, long now) {
                GameHistory.of(gamemode).add(account(), result, count, now);
            }

            @Override
            public void left(int count, long at) {
                GameHistory.of(gamemode).left(account(), count, at);
            }

            @Override
            public void settleLeft(boolean cameBack) {
                String account = account();
                GameHistory history = GameHistory.of(gamemode);
                // Reads the file
                Handler.asExecutor(() -> history.settleLeft(account, cameBack));
            }
        };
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
            this.lost = false;
            if (!this.running) {
                // Otherwise this may be the move into the game itself, or it is only known later that it was left
                this.unrated = false;
            }
            this.team = null;
            leaveWorld();
            if (!this.playing) {
                // What takes a game back comes in the same world: later it would be about one that was not recognised
                this.game.clear();
            }
        }
        if (state.getTeam() != null) {
            this.team = state.getTeam();
        }
    }

    String getTeam() {
        return this.team;
    }

    /**
     * The game may have ended, or was none, so leaving is no loss any more unless the player is out.
     * Also to be told while the mod is off, when an end goes unseen, and in a lobby.
     */
    public void mayBeOver() {
        this.running = false;
    }

    /** For the recording. */
    public String describe() {
        return (this.playing ? "playing" : "not playing") + (this.running ? ", running" : "") + (this.out ? ", out" : "")
                + (this.lost ? ", lost" : "") + (this.unrated ? ", unrated" : "") + (this.leftLoss != null ? ", left with a loss" : "")
                + (this.team == null ? "" : ", team " + this.team);
    }

    public String getGamemode() {
        return this.gamemode;
    }

    /** The nick the player is known to have, or null. For the recording. */
    public static String knownNick() {
        return nick;
    }

    /** Whether the game is known to go on. */
    boolean isRunning() {
        return this.running;
    }

    /** The game is given up. Before its end that is a loss, until the player comes back. */
    public void leave(long now) {
        if (this.lost) {
            // Counted already
            this.out = false;
        } else if (this.running || this.out) {
            finish(false, now);
            // Nothing in there if the game does not count
            if (!this.game.isEmpty()) {
                this.leftLoss = this.game.get(this.game.size() - 1);
                this.history.left(1, this.leftLoss.at);
            }
        }
        this.leftUnrated |= this.unrated;
        this.unrated = false;
        this.playing = false;
        this.game.clear();
    }

    /** Nobody is left to win for the player. Counts as if left, since they can come back to watch, and the loss would count again. */
    void lose(long now) {
        boolean unrated = this.unrated;
        this.out = true;
        leave(now);
        this.lost = true;
        // The game goes on, and what it still brings does not count either
        this.unrated = unrated;
    }

    /** Whether the loss is counted, but the player is still in the game. */
    boolean isLost() {
        return this.lost;
    }

    /** The player came back into the game they had left, so its result is open again. */
    void comeBack() {
        this.lost = false;
        if (!this.playing) {
            settleLeft(true);
            play();
        }
        this.running = true;
        this.unrated |= this.leftUnrated;
    }

    /** @param cameBack whether the loss for leaving is taken back, rather than being final now */
    private void settleLeft(boolean cameBack) {
        if (this.leftLoss != null) {
            if (cameBack) {
                takeBack(this.leftLoss);
            }
            this.history.left(-1, this.leftLoss.at);
            this.leftLoss = null;
        } else if (this.firstGame) {
            this.history.settleLeft(cameBack);
        }
        this.firstGame = false;
    }

    /**
     * Takes up the nick the account in use had when it was last seen: Hypixel keeps a nick until it is
     * reset, also over a restart of Minecraft. The client may switch accounts while it runs.
     */
    public static void followAccount() {
        String account = account();
        // Without a nick it is looked up again: the config may have been locked at the start
        if (!account.equals(nickAccount) || nick == null) {
            nickAccount = account;
            nick = ModConfig.getInstance().getNick(account);
        }
    }

    /** {@link #offerNick}, and remembers a change for the next start. */
    public static void followNick(String line) {
        String before = nick;
        offerNick(line);
        if (!Objects.equals(before, nick)) {
            ModConfig.getInstance().setNick(account(), nick);
            ModConfig.getInstance().save();
        }
    }

    /** Follows /nick, since a nicked player's lines name the nick. Offer lines from anywhere on Hypixel. */
    static void offerNick(String line) {
        String text = clean(line);
        Matcher nicked = NICKED.matcher(text);
        if (nicked.matches()) {
            nick = nicked.group(1);
        } else if (text.startsWith("Your nick has been reset")) {
            nick = null;
        }
    }

    /** Counts one result, which also shows that a game is being played, unless it is lost already. */
    void count(GameResult result, long now) {
        if (this.unrated) {
            return;
        }
        if (!this.lost) {
            play();
        }
        Recorder.write("count", "gamemode", this.gamemode, "result", result, "n", 1);
        this.counts.add(result, 1);
        this.game.add(new Counted(result, now));
        this.history.add(result, 1, now);
    }

    /** A new game has begun, whatever became of the last one. */
    void startGame() {
        this.lost = false;
        this.out = false;
        this.playing = false;
        this.leftUnrated = false;
        play();
        this.running = true;
    }

    private void play() {
        if (!this.playing) {
            settleLeft(false);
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
        this.running = false;
        this.out = false;
    }

    /** Takes back what the last game brought, because it does not count for the player's stats. */
    void undoGame() {
        for (Counted counted : this.game) {
            takeBack(counted);
        }
        this.game.clear();
        this.playing = false;
        this.running = false;
        this.out = false;
    }

    private void takeBack(Counted counted) {
        Recorder.write("count", "gamemode", this.gamemode, "result", counted.result, "n", -1);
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
        Recorder.write("unrated", "gamemode", this.gamemode);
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

    /** Whether a chat message names the player, by the real name or the nick, see {@link NameMention}. */
    public static boolean isMentioned(String message) {
        Minecraft mc = Minecraft.getMinecraft();
        return mc.thePlayer != null
                && (NameMention.isIn(message, mc.thePlayer.getName()) || NameMention.isIn(message, nick));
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
