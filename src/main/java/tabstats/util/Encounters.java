package tabstats.util;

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
 * <p>A game counts from its start on, if that was seen (see {@link GameState}), so a pre-game lobby that is left again does not.
 * Use it on the client thread.
 */
public final class Encounters {
    private static final Encounters INSTANCE = new Encounters(GameState.get());

    /**
     * Players are noted this long after the start, when the tab lists the game and no longer the
     * lobby.
     */
    public static final long SETTLE_MS = 5_000L;

    private final GameState game;
    /** Keyed by what {@link #identity} makes of a player. */
    private final Map<Object, Integer> games = new HashMap<>();
    /** Who is already counted for the game that started at {@link #countedAt}. */
    private final Set<Object> counted = new HashSet<>();
    private long countedAt;

    Encounters(GameState game) {
        this.game = game;
    }

    public static Encounters get() {
        return INSTANCE;
    }

    /**
     * Whether the player is in a game that counts, its end included: that may come before anyone was
     * noted. Not one they came back into: it did already.
     */
    private boolean isPlaying() {
        return isInGame() && this.game.sawStart();
    }

    private boolean isInGame() {
        return this.game.getPhase() == GameState.Phase.RUNNING || this.game.getPhase() == GameState.Phase.OVER;
    }

    /** Whether a game is on whose players should be offered to {@link #meet}. */
    public boolean isMeeting(long now) {
        return isPlaying() && now - this.game.getStartedAt() >= SETTLE_MS;
    }

    /** Counts a player of the running game, once however often they are offered. */
    public void meet(UUID uuid, String name, long now) {
        Object player = identity(uuid, name);
        if (player == null || !isMeeting(now)) {
            return;
        }

        if (this.countedAt != this.game.getStartedAt()) {
            this.countedAt = this.game.getStartedAt();
            this.counted.clear();
        }
        if (this.counted.add(player)) {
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

        // In the next lobby, what was counted belongs to the game before
        boolean isCounted = isInGame() && this.countedAt == this.game.getStartedAt() && this.counted.contains(player);
        int count = this.games.getOrDefault(player, 0);
        return (preGame || isPlaying()) && !isCounted ? count + 1 : count;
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
