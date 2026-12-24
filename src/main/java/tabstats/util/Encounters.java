package tabstats.util;

import java.lang.ref.WeakReference;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * In how many games each player was since Minecraft was started, for the {@code SEEN} column:
 * whoever keeps turning up may be sniping. All gamemodes count together. Kept in memory only, so
 * it starts from zero with every start of Minecraft.
 *
 * <p>A nicked player is counted under the nick, for as long as they keep it: nothing tells who is
 * behind it, so neither a new nick nor the real name carries the count on.
 *
 * <p>A game counts from its start banner on, so a pre-game lobby that is left again does not.
 * Use it on the client thread.
 */
public final class Encounters {
    private static final Encounters INSTANCE = new Encounters();

    /**
     * Players are noted this long after the start banner, when the tab lists the game and no longer
     * the lobby. A world change until then may be the move into the game itself.
     */
    private static final long SETTLE_MS = 5_000L;

    /** Keyed by what {@link #identity} makes of a player. */
    private final Map<Object, Integer> games = new HashMap<>();

    private WeakReference<Object> world = new WeakReference<>(null);
    private boolean playing;
    private long startedAt;
    /** Whether the result of the game in this world was shown: any banner after that starts nothing. */
    private boolean over;
    /** Who is already counted for the game being played. */
    private final Set<Object> counted = new HashSet<>();

    Encounters() {
    }

    public static Encounters get() {
        return INSTANCE;
    }

    /** Leaving the world ends the game, unless it has only just started. */
    public void enterWorld(Object current, long now) {
        if (current == null || current == this.world.get()) {
            return;
        }

        this.world = new WeakReference<>(current);
        this.over = false;
        if (this.playing && now - this.startedAt >= SETTLE_MS) {
            this.playing = false;
            this.counted.clear();
        }
    }

    /** The start banner was shown. A second one in the same world does not make a second game. */
    public void gameStarted(long now) {
        if (!this.playing && !this.over) {
            this.playing = true;
            this.startedAt = now;
        }
    }

    /** The result banner was shown. Banners about rewards or a new level may follow it. */
    public void gameEnded() {
        this.over = true;
    }

    /**
     * The player is waiting in a pre-game lobby. A game thought to be on was left right after its
     * start, and whoever waits here was not in it.
     */
    public void waiting() {
        this.playing = false;
        this.counted.clear();
    }

    /** Whether a game is on whose players should be offered to {@link #meet}. */
    public boolean isMeeting(long now) {
        return this.playing && now - this.startedAt >= SETTLE_MS;
    }

    /** Counts a player of the running game, once however often they are offered. */
    public void meet(UUID uuid, String name, long now) {
        Object player = identity(uuid, name);
        if (player != null && isMeeting(now) && this.counted.add(player)) {
            this.games.merge(player, 1, Integer::sum);
        }
    }

    /**
     * How many games the player was in, the one at hand included.
     *
     * @param preGame whether the player is waiting in the same pre-game lobby: that game is not
     *                counted yet, but would be the next one
     */
    public int gamesWith(UUID uuid, String name, boolean preGame) {
        Object player = identity(uuid, name);
        if (player == null) {
            return 0;
        }

        int count = this.games.getOrDefault(player, 0);
        boolean uncounted = (preGame || this.playing) && !this.counted.contains(player);
        return uncounted ? count + 1 : count;
    }

    /**
     * What a player is recognised by in the next game: the UUID of a real account (version 4), but
     * the name of a nick. A nick's UUID belongs to nobody - version 1 in the tab list, and a
     * version 3 placeholder of the mod's own when the nick was read in chat. Null for anything
     * else, which is no player to count.
     */
    private static Object identity(UUID uuid, String name) {
        int version = uuid == null ? 0 : uuid.version();
        if (version == 4) {
            return uuid;
        }
        return (version == 1 || version == 3) && name != null ? name.toLowerCase(Locale.ROOT) : null;
    }
}
