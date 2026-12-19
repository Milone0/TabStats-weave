package tabstats.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HealthLabelsTest {
    @Test
    void heartsAndHealthWordsCount() {
        assertTrue(HealthLabels.isHealth("\u00a7c\u2764", false));
        assertTrue(HealthLabels.isHealth(" \u2665 ", false));
        assertTrue(HealthLabels.isHealth("\u2764\uFE0F", false));
        assertTrue(HealthLabels.isHealth("\u00a7lHP", false));
        assertTrue(HealthLabels.isHealth("Health", false));
    }

    @Test
    void anObjectiveDrawnAsHeartsCountsWhateverItsTitle() {
        assertTrue(HealthLabels.isHealth("whatever", true));
        assertTrue(HealthLabels.isHealth(null, true));
    }

    @Test
    void otherObjectivesDoNot() {
        assertFalse(HealthLabels.isHealth("\u00a7eKills", false));
        assertFalse(HealthLabels.isHealth("\u00a7e\u00a7lBED WARS", false));
        assertFalse(HealthLabels.isHealth("HP left: 3", false));
        assertFalse(HealthLabels.isHealth("", false));
        assertFalse(HealthLabels.isHealth(null, false));
    }
}
