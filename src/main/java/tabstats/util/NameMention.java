package tabstats.util;

import java.util.Arrays;
import java.util.Locale;

/**
 * Whether a chat message names a player, also when the name is misspelled: a few letters may be
 * missing, wrong, swapped or too many, as long as about 80 % of the name is right. Case and
 * underscores do not matter, and a name may be written in several words. In a short name no letter may be
 * wrong, as that is how ordinary words differ from it: "might" is not Night.
 */
public final class NameMention {
    /** One mistake is allowed for this many characters of the name, so none in a name of up to four. */
    private static final int CHARS_PER_MISTAKE = 5;
    /** From this length on, a wrong letter is a mistake like any other. */
    private static final int MIN_REPLACED = 7;
    /** Shorter names turn up in ordinary sentences when words are put together: "to by" is not Toby. */
    private static final int MIN_JOINED = 6;
    /** From this length on, a name written in several words may have mistakes as well. */
    private static final int MIN_JOINED_MISSPELLED = 8;

    private NameMention() {
    }

    public static boolean isIn(String message, String name) {
        if (message == null || name == null || name.isEmpty()) {
            return false;
        }

        // As it is, for names that are little more than underscores
        for (String word : message.split("[^\\p{L}\\p{N}_]+")) {
            if (word.equalsIgnoreCase(name)) {
                return true;
            }
        }

        String wanted = name.replace("_", "").toLowerCase(Locale.ROOT);
        if (wanted.length() < 3) {
            return false;
        }

        int mistakes = wanted.length() / CHARS_PER_MISTAKE;
        int joinedMistakes = wanted.length() < MIN_JOINED_MISSPELLED ? 0 : mistakes;
        String[] words = message.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+");
        for (int first = 0; first < words.length; first++) {
            if (isClose(words[first], wanted, mistakes)) {
                return true;
            }
            if (wanted.length() < MIN_JOINED || words[first].isEmpty()) {
                continue;
            }

            StringBuilder joined = new StringBuilder(words[first]);
            for (int next = first + 1; next < words.length && joined.length() < wanted.length() + joinedMistakes; next++) {
                joined.append(words[next]);
                if (isClose(joined.toString(), wanted, joinedMistakes)) {
                    return true;
                }
            }
        }
        return false;
    }

    private static boolean isClose(String word, String wanted, int mistakes) {
        // As much as leaving the letter out and putting in another, which is one mistake too many
        int replacing = wanted.length() < MIN_REPLACED ? 2 : 1;
        return Math.abs(word.length() - wanted.length()) <= mistakes && distance(word, wanted, replacing) <= mistakes;
    }

    /** How many letters have to be added, removed, replaced or swapped with their neighbour to get from one to the other. */
    static int distance(String a, String b) {
        return distance(a, b, 1);
    }

    /** @param replacing what a replaced letter counts */
    private static int distance(String a, String b, int replacing) {
        int[] beforeLast = new int[b.length() + 1];
        int[] last = new int[b.length() + 1];
        int[] row = new int[b.length() + 1];
        Arrays.setAll(last, i -> i);
        for (int i = 1; i <= a.length(); i++) {
            row[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int replaced = last[j - 1] + (a.charAt(i - 1) == b.charAt(j - 1) ? 0 : replacing);
                row[j] = Math.min(replaced, Math.min(last[j], row[j - 1]) + 1);
                if (i > 1 && j > 1 && a.charAt(i - 1) == b.charAt(j - 2) && a.charAt(i - 2) == b.charAt(j - 1)) {
                    row[j] = Math.min(row[j], beforeLast[j - 2] + 1);
                }
            }
            int[] free = beforeLast;
            beforeLast = last;
            last = row;
            row = free;
        }
        return last[b.length()];
    }
}
