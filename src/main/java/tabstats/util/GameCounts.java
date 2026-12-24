package tabstats.util;

import java.util.EnumMap;
import java.util.Map;

/** How often each {@link GameResult} happened over some stretch of time. */
public final class GameCounts {
    private final Map<GameResult, Integer> counts = new EnumMap<>(GameResult.class);

    public void add(GameResult result, int count) {
        this.counts.merge(result, count, Integer::sum);
    }

    public int get(GameResult result) {
        return this.counts.getOrDefault(result, 0);
    }

    void clear() {
        this.counts.clear();
    }
}
