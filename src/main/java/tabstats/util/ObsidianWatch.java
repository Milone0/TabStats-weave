package tabstats.util;

import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;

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

    /** Where obsidian was placed and still stands. Network thread only. */
    private final Set<Object> standing = new HashSet<>();
    /** Client thread only. */
    private final Map<String, Long> lastPlaced = new HashMap<>();

    /**
     * Takes one block change as the server announces it. The server also repeats a block that did
     * not change, when somebody clicks it or fails to break it, and that is no news.
     *
     * @param position where it is; anything with equals
     * @param obsidian whether it is obsidian now
     * @return whether no earlier change told of obsidian there. It was placed just now, unless the
     *         client's world has it already, from before it came into view - which only the client
     *         thread can tell
     */
    public boolean changed(Object position, boolean obsidian) {
        if (!obsidian) {
            this.standing.remove(position);
            return false;
        }
        return this.standing.add(position);
    }

    /** Forgets every block, as for a new world. Network thread, like {@link #changed}. */
    public void forgetBlocks() {
        this.standing.clear();
    }

    /**
     * Forgets the blocks of a part of the map that is sent anew or no longer looked after: what
     * happens there meanwhile is not announced. Network thread.
     */
    public void forgetBlocks(Predicate<Object> gone) {
        this.standing.removeIf(gone);
    }

    /**
     * Takes one obsidian block that was placed.
     *
     * @param candidates everyone with a team the client can see, the player and their team included
     * @return the team to report, {@link #UNKNOWN} when it is anyone's guess, or null for no message
     */
    public String placed(List<Candidate> candidates, String ownTeam, long now) {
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

    /** Forgets who placed any, as for a new game. */
    public void reset() {
        this.lastPlaced.clear();
    }
}
