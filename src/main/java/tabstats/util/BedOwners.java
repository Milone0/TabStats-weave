package tabstats.util;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.ToIntFunction;

/**
 * Whose bed is whose. A bed looks the same for every team in 1.8.9, so it is learned from where
 * players appear: at their own bed, when the game starts and whenever they respawn.
 *
 * <p>Holds no game state, so it can be tested without a client.
 *
 * @param <P> a position
 */
public final class BedOwners<P> {
    /** Beds of teams were never seen to differ at all in height, decoration by 9 blocks and more. */
    private static final int SAME_HEIGHT = 4;

    private final Map<P, String> owners = new HashMap<>();
    /** Every team that was seen in the game, also when all of its players have left by now. */
    private final Set<String> teams = new HashSet<>();
    private final Set<String> bedless = new HashSet<>();
    /** The last respawn that spoke against what is known. */
    private P doubtedBed;
    private String doubtingTeam;

    /** A team takes part in the game. */
    public void plays(String team) {
        this.teams.add(team);
    }

    /** The bed of a team was destroyed, wherever it stood. */
    public void bedDestroyed(String team) {
        this.bedless.add(team);
    }

    /** Somebody was near a bed as the game started. Never replaces what is known already. */
    public void startedAt(P bed, String team) {
        if (!this.owners.containsKey(bed) && !this.owners.containsValue(team)) {
            this.owners.put(bed, team);
        }
    }

    /**
     * Somebody respawned near a bed. Against what is known already it takes two respawns that agree: now and
     * then a player still seems to be where they died.
     */
    public void respawnedAt(P bed, String team) {
        P before = bedOf(team);
        if (bed.equals(before)) {
            if (bed.equals(this.doubtedBed) || team.equals(this.doubtingTeam)) {
                forgetDoubt();
            }
            return;
        }

        boolean contradicts = before != null || this.owners.containsKey(bed);
        if (contradicts && !(bed.equals(this.doubtedBed) && team.equals(this.doubtingTeam))) {
            this.doubtedBed = bed;
            this.doubtingTeam = team;
            return;
        }

        forgetDoubt();
        if (before != null) {
            this.owners.remove(before);
        }
        this.owners.put(bed, team);
    }

    private P bedOf(String team) {
        for (Map.Entry<P, String> entry : this.owners.entrySet()) {
            if (entry.getValue().equals(team)) {
                return entry.getKey();
            }
        }
        return null;
    }

    private void forgetDoubt() {
        this.doubtedBed = null;
        this.doubtingTeam = null;
    }

    /**
     * The team a standing bed belongs to, or null when that is not known.
     *
     * @param byExclusion whether a bed nobody was seen at may go to the only team left that still has
     *                    one. That takes having watched the game from the start: a team that was gone
     *                    before is not known to be missing here
     */
    public String ownerOf(P bed, boolean byExclusion) {
        String owner = this.owners.get(bed);
        if (owner != null || !byExclusion) {
            return owner;
        }

        String left = null;
        for (String team : this.teams) {
            if (!isBedSought(team)) {
                continue;
            }
            if (left != null) {
                return null;
            }
            left = team;
        }
        return left;
    }

    /**
     * The beds that can be a team's. All teams have theirs at the same height, and some maps have more
     * beds as decoration far above or below. Until two beds with a known team agree on the
     * height, and more than on any other, every bed counts: a single one may be wrong.
     */
    public List<P> teamBeds(Collection<P> beds, ToIntFunction<P> height) {
        Map<Integer, Integer> votes = new HashMap<>();
        for (P bed : this.owners.keySet()) {
            votes.merge(height.applyAsInt(bed), 1, Integer::sum);
        }

        int most = 0;
        int usual = 0;
        boolean tied = false;
        for (Map.Entry<Integer, Integer> vote : votes.entrySet()) {
            tied = vote.getValue() == most || tied && vote.getValue() < most;
            if (vote.getValue() > most) {
                most = vote.getValue();
                usual = vote.getKey();
            }
        }

        List<P> found = new ArrayList<>(beds);
        if (most > 1 && !tied) {
            int level = usual;
            found.removeIf(bed -> Math.abs(height.applyAsInt(bed) - level) > SAME_HEIGHT);
        }
        return found;
    }

    /**
     * Whether at most one bed is left that could be that of the last team. With more of them some are
     * only part of the map, and nothing says which one is the team's.
     *
     * @param beds every bed found in this game, the destroyed ones too
     */
    public boolean isAtMostOneLeft(Collection<P> beds) {
        int left = 0;
        for (P bed : beds) {
            if (!this.owners.containsKey(bed)) {
                left++;
            }
        }
        for (String team : this.bedless) {
            // One of them was this team's, whether or not it was in sight when it was destroyed
            if (!this.owners.containsValue(team)) {
                left--;
            }
        }
        return left <= 1;
    }

    /** Whether the bed of a team still stands as far as known, but not which one it is. */
    public boolean isBedSought(String team) {
        return !this.bedless.contains(team) && !this.owners.containsValue(team);
    }

    /** Forgets everything, as for a new game. */
    public void reset() {
        this.owners.clear();
        this.teams.clear();
        this.bedless.clear();
        forgetDoubt();
    }
}
