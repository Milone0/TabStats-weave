package tabstats.util;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Decides which obsidian block is worth a message, and whose it is.
 *
 * <p>The server says that a block was placed but not by whom, so the placer is guessed: somebody in
 * reach of the block, preferably with obsidian in hand. A bed takes several blocks to cover, so a
 * team is reported once and then not again until it has placed none for {@value #QUIET_MS} ms.
 *
 * <p>Holds no game state, so it can be tested without a client.
 */
public final class ObsidianWatch {
    /** Reach, plus some for a player who has moved on by the time the block arrives. */
    public static final double REACH = 7.0;
    static final long QUIET_MS = 30_000L;
    /** Stands for a team when nobody was seen near the block. */
    public static final String UNKNOWN = "";

    /** A player who may have placed the block. */
    public static final class Candidate {
        private final String team;
        private final double distance;
        private final boolean holdingObsidian;

        public Candidate(String team, double distance, boolean holdingObsidian) {
            this.team = team;
            this.distance = distance;
            this.holdingObsidian = holdingObsidian;
        }

        private boolean isLikelierThan(Candidate other) {
            if (this.holdingObsidian != other.holdingObsidian) {
                return this.holdingObsidian;
            }
            return this.distance < other.distance;
        }
    }

    /** Blocks already seen: the server repeats one when somebody fails to break it. */
    private final Set<Object> seen = new HashSet<>();
    private final Map<String, Long> lastPlaced = new HashMap<>();

    /**
     * Takes one obsidian block the server announced.
     *
     * @param position   where it is; anything with equals
     * @param candidates everyone with a team the client can see, the player and their team included
     * @return the team to report, {@link #UNKNOWN} when it is anyone's guess, or null for no message
     */
    public String placed(Object position, List<Candidate> candidates, String ownTeam, long now) {
        if (!this.seen.add(position)) {
            return null;
        }

        Candidate placer = null;
        for (Candidate candidate : candidates) {
            if (candidate.distance <= REACH && (placer == null || candidate.isLikelierThan(placer))) {
                placer = candidate;
            }
        }

        String team = placer == null ? UNKNOWN : placer.team;
        if (team.equals(ownTeam)) {
            return null;
        }

        // A block nobody was seen near most likely belongs to whoever has just been reported
        boolean quiet = UNKNOWN.equals(team) ? quietSince(now, this.lastPlaced.values())
                : quietSince(now, Collections.singleton(this.lastPlaced.get(team)));
        this.lastPlaced.put(team, now);
        return quiet ? team : null;
    }

    private static boolean quietSince(long now, Iterable<Long> times) {
        for (Long time : times) {
            if (time != null && now - time < QUIET_MS) {
                return false;
            }
        }
        return true;
    }

    /** Forgets everything, as for a new game. */
    public void reset() {
        this.seen.clear();
        this.lastPlaced.clear();
    }
}
