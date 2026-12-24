package tabstats.util;

import java.util.EnumMap;
import java.util.Map;

/** How often each {@link BedwarsResult} happened over some stretch of time. */
public final class BedwarsCounts {
    private final Map<BedwarsResult, Integer> counts = new EnumMap<>(BedwarsResult.class);

    public void add(BedwarsResult result, int count) {
        this.counts.merge(result, count, Integer::sum);
    }

    public int get(BedwarsResult result) {
        return this.counts.getOrDefault(result, 0);
    }

    void clear() {
        this.counts.clear();
    }
}
