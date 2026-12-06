package tabstats.util;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Tells when something comes close to a point, once per approach.
 *
 * <p>Whoever comes within {@code alertDistance} is reported once. They are reported again only
 * after going back beyond {@code rearmDistance} - the gap between the two keeps a player who
 * walks along the edge from being reported over and over. Whoever is no longer seen at all counts
 * as gone, so they are reported again when they return.
 *
 * <p>Holds no game state, so it can be tested without a client.
 *
 * @param <K> what identifies one of the things watched, such as a player's UUID
 */
public final class ApproachTracker<K> {
    private final double alertDistance;
    private final double rearmDistance;
    /** Everyone reported and not yet gone back beyond the rearm distance. */
    private final Set<K> reported = new HashSet<>();

    public ApproachTracker(double alertDistance, double rearmDistance) {
        if (alertDistance < 0 || rearmDistance < alertDistance) {
            throw new IllegalArgumentException("need 0 <= alertDistance <= rearmDistance");
        }
        this.alertDistance = alertDistance;
        this.rearmDistance = rearmDistance;
    }

    /**
     * Takes the distances as they are now and returns who has just come close, in the order the
     * map gives them.
     *
     * @param distances everyone seen right now, to their distance from the point
     */
    public List<K> update(Map<K, Double> distances) {
        this.reported.removeIf(key -> {
            Double distance = distances.get(key);
            return distance == null || distance > this.rearmDistance;
        });

        List<K> arrived = new ArrayList<>();
        for (Map.Entry<K, Double> entry : distances.entrySet()) {
            Double distance = entry.getValue();
            if (distance != null && distance <= this.alertDistance && this.reported.add(entry.getKey())) {
                arrived.add(entry.getKey());
            }
        }
        return arrived;
    }

    /** Forgets everyone, as for a new game. */
    public void reset() {
        this.reported.clear();
    }
}
