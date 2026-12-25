package tabstats.util;

import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;

/**
 * Remembers the obsidian around every bed and decides when it is worth a message.
 *
 * <p>Only blocks in a loaded chunk are to be told about. What was last seen elsewhere stays as it
 * was, so obsidian placed out of sight is noticed once its chunk is loaded again.
 *
 * <p>Holds no game state, so it can be tested without a client.
 *
 * @param <P> a position
 */
public final class ObsidianWatch<P> {
    /** Stands for a team when nobody knows whose bed it is. */
    public static final String UNKNOWN = "";

    private static final class Bed<P> {
        private final Set<P> placed = new HashSet<>();
        /** There from the start of the game, so nobody placed it. */
        private final Set<P> partOfMap = new HashSet<>();
        /** What was said about the obsidian that stands, or null when nothing was. */
        private String reported;
    }

    private final Map<P, Bed<P>> beds = new HashMap<>();

    /**
     * Takes a block near a bed as it is right now.
     *
     * @param gameStarting whether nobody can have bought any yet: the obsidian belongs to the map
     */
    public void saw(P bed, P position, boolean obsidian, boolean gameStarting) {
        Bed<P> known = this.beds.computeIfAbsent(bed, key -> new Bed<>());
        if (!obsidian) {
            known.placed.remove(position);
            known.partOfMap.remove(position);
        } else if (gameStarting) {
            known.partOfMap.add(position);
        } else if (!known.partOfMap.contains(position)) {
            known.placed.add(position);
        }
    }

    /**
     * Whom to report for the obsidian at a bed. Each bed is reported once for as long as any of it
     * stands, and once more when it was {@link #UNKNOWN} whose it is and that is found out.
     *
     * @param team whose bed it is, or null when that is not known
     * @return the team, {@link #UNKNOWN}, or null for no message
     */
    public String report(P bed, String team, String ownTeam) {
        Bed<P> known = this.beds.get(bed);
        if (known == null) {
            return null;
        }
        if (known.placed.isEmpty()) {
            known.reported = null;
            return null;
        }

        if (team == null ? known.reported != null : team.equals(ownTeam) || team.equals(known.reported)) {
            return null;
        }
        known.reported = team == null ? UNKNOWN : team;
        return known.reported;
    }

    /** Forgets everything, as for a new game. */
    public void reset() {
        this.beds.clear();
    }
}
