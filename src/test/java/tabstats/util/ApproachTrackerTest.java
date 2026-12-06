package tabstats.util;

import org.junit.jupiter.api.Test;

import java.util.Arrays;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ApproachTrackerTest {

    private static Map<String, Double> at(Object... pairs) {
        Map<String, Double> distances = new LinkedHashMap<>();
        for (int i = 0; i < pairs.length; i += 2) {
            distances.put((String) pairs[i], ((Number) pairs[i + 1]).doubleValue());
        }
        return distances;
    }

    private static ApproachTracker<String> tracker() {
        return new ApproachTracker<>(30.0, 36.0);
    }

    @Test
    void reportsWhoComesWithinTheAlertDistance() {
        ApproachTracker<String> tracker = tracker();
        assertTrue(tracker.update(at("Hans", 50, "Klaus", 31)).isEmpty());
        assertEquals(Collections.singletonList("Klaus"), tracker.update(at("Hans", 50, "Klaus", 30)));
    }

    @Test
    void reportsEachApproachOnlyOnce() {
        ApproachTracker<String> tracker = tracker();
        assertEquals(Collections.singletonList("Hans"), tracker.update(at("Hans", 20)));
        assertTrue(tracker.update(at("Hans", 5)).isEmpty());
        assertTrue(tracker.update(at("Hans", 29)).isEmpty());
    }

    @Test
    void walkingAlongTheEdgeIsNotReportedAgain() {
        ApproachTracker<String> tracker = tracker();
        tracker.update(at("Hans", 29));
        assertTrue(tracker.update(at("Hans", 34)).isEmpty());
        assertTrue(tracker.update(at("Hans", 29)).isEmpty());
    }

    @Test
    void reportsAgainAfterGoingBackBeyondTheRearmDistance() {
        ApproachTracker<String> tracker = tracker();
        tracker.update(at("Hans", 29));
        tracker.update(at("Hans", 37));
        assertEquals(Collections.singletonList("Hans"), tracker.update(at("Hans", 29)));
    }

    @Test
    void someoneNoLongerSeenIsReportedAgainWhenBack() {
        ApproachTracker<String> tracker = tracker();
        tracker.update(at("Hans", 10));
        tracker.update(at());
        assertEquals(Collections.singletonList("Hans"), tracker.update(at("Hans", 10)));
    }

    @Test
    void reportsSeveralAtOnceInMapOrder() {
        ApproachTracker<String> tracker = tracker();
        assertEquals(Arrays.asList("Klaus", "Hans"), tracker.update(at("Klaus", 3, "Ute", 40, "Hans", 12)));
    }

    @Test
    void resetForgetsWhoWasReported() {
        ApproachTracker<String> tracker = tracker();
        tracker.update(at("Hans", 10));
        tracker.reset();
        assertEquals(Collections.singletonList("Hans"), tracker.update(at("Hans", 10)));
    }

    @Test
    void rejectsARearmDistanceBelowTheAlertDistance() {
        assertThrows(IllegalArgumentException.class, () -> new ApproachTracker<String>(30.0, 20.0));
    }
}
