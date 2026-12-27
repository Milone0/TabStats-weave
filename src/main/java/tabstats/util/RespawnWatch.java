package tabstats.util;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * Tells who has just respawned: a player who was dead, and so in no team, and is back in it.
 *
 * <p>The tab list may say so before the player is moved to their base, when they still seem to be
 * where they died - possibly at somebody else's bed. So their position counts only from
 * {@value #SETTLE_MS} ms later on, and only until they may have walked away. For the same reason a
 * respawn that was not watched, as the mod was off or the player not listed, does not count.
 *
 * @param <K> what a player is recognised by
 */
public final class RespawnWatch<K> {
    static final long SETTLE_MS = 500L;
    static final long EXPIRE_MS = 2_500L;
    /** Updates further apart than this may have missed the respawn itself. */
    static final long MAX_GAP_MS = 1_000L;

    /** Who is dead, and when they were last seen to be. */
    private final Map<K, Long> deadAt = new HashMap<>();
    private final Map<K, Long> respawnedAt = new HashMap<>();

    /** Call regularly for everyone who has a team, or had one. */
    public void update(K player, boolean dead, long now) {
        if (dead) {
            this.deadAt.put(player, now);
            this.respawnedAt.remove(player);
            return;
        }

        Long lastDead = this.deadAt.remove(player);
        if (lastDead != null && now - lastDead <= MAX_GAP_MS) {
            this.respawnedAt.put(player, now);
        }
    }

    /** Everyone who stands near their spawn right now. */
    public List<K> atSpawn(long now) {
        this.respawnedAt.values().removeIf(at -> now - at > EXPIRE_MS);
        List<K> players = new ArrayList<>();
        for (Map.Entry<K, Long> entry : this.respawnedAt.entrySet()) {
            if (now - entry.getValue() >= SETTLE_MS) {
                players.add(entry.getKey());
            }
        }
        return players;
    }

    /** The player's spawn is found, so there is no need to look again. */
    public void done(K player) {
        this.respawnedAt.remove(player);
    }

    /** Forgets everyone, as for a new game. */
    public void reset() {
        this.deadAt.clear();
        this.respawnedAt.clear();
    }
}
