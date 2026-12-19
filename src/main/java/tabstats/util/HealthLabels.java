package tabstats.util;

import java.util.Locale;

/**
 * Tells a scoreboard objective that holds health from any other. The client is never told an
 * objective's criteria, only its title and how to draw it, so that is what has to do: Hypixel
 * titles its health objectives with a heart, and the tab list draws a health objective as hearts.
 */
public final class HealthLabels {
    private HealthLabels() {
    }

    /**
     * @param displayName the objective's title, colour codes and all
     * @param drawnAsHearts whether the objective's render type is HEARTS
     */
    public static boolean isHealth(String displayName, boolean drawnAsHearts) {
        if (drawnAsHearts) {
            return true;
        }

        String label = ChatColor.stripColor(displayName);
        if (label == null) {
            return false;
        }

        // U+FE0F asks for the emoji form of the heart; it says nothing about what the score is
        label = label.replace("\uFE0F", "").trim().toLowerCase(Locale.ROOT);
        return label.equals("\u2764")     // ❤
                || label.equals("\u2665") // ♥
                || label.equals("hp")
                || label.equals("health");
    }
}
