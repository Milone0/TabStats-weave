package tabstats.update;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Compares the mod's version strings, like {@code 1.3.0-weave.7}, and the release tags they are
 * published under, like {@code v1.3.0-weave.7}. Only the numbers count, read left to right:
 * {@code 1.3.0-weave.7} is {@code 1, 3, 0, 7}, so a new upstream version beats any weave build of
 * an older one, and the weave build number decides between ports of the same upstream version.
 */
public final class Versions {
    private static final Pattern NUMBER = Pattern.compile("\\d+");

    private Versions() {
    }

    /** The tag without its leading {@code v}: the version the release's jar carries. */
    public static String fromTag(String tag) {
        if (tag == null) {
            return null;
        }

        String trimmed = tag.trim();
        return trimmed.startsWith("v") || trimmed.startsWith("V") ? trimmed.substring(1) : trimmed;
    }

    /**
     * @return below zero when {@code a} is older, zero when the two are the same version, above
     *         zero when {@code a} is newer
     * @throws IllegalArgumentException when either has no number in it at all
     */
    public static int compare(String a, String b) {
        List<Long> left = numbers(a);
        List<Long> right = numbers(b);
        if (left.isEmpty() || right.isEmpty()) {
            throw new IllegalArgumentException("Not a version: " + (left.isEmpty() ? a : b));
        }

        for (int i = 0; i < Math.max(left.size(), right.size()); i++) {
            long l = i < left.size() ? left.get(i) : 0L;
            long r = i < right.size() ? right.get(i) : 0L;
            if (l != r) {
                return Long.compare(l, r);
            }
        }
        return 0;
    }

    /** Whether {@code candidate} is a later version than {@code current}; false if either is unreadable. */
    public static boolean isNewer(String candidate, String current) {
        try {
            return compare(candidate, current) > 0;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private static List<Long> numbers(String version) {
        List<Long> numbers = new ArrayList<>();
        if (version == null) {
            return numbers;
        }

        Matcher matcher = NUMBER.matcher(version);
        while (matcher.find()) {
            try {
                numbers.add(Long.parseLong(matcher.group()));
            } catch (NumberFormatException ex) {
                numbers.add(Long.MAX_VALUE);
            }
        }
        return numbers;
    }
}
