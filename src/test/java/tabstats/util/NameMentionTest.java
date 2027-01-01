package tabstats.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NameMentionTest {
    private static void assertNamed(String name, String message) {
        assertTrue(NameMention.isIn(message, name), name + " in: " + message);
    }

    private static void assertNotNamed(String name, String message) {
        assertFalse(NameMention.isIn(message, name), name + " in: " + message);
    }

    @Test
    void theNameIsFoundWhateverItsCaseAndWhateverIsAroundIt() {
        assertNamed("Milone0", "milone0");
        assertNamed("Milone0", "hey @MILONE0, party?");
        assertNamed("Hans", "gg hans!");
        assertNamed("Bob", "bob join");
    }

    @Test
    void aFewMistakesAreForgiven() {
        assertNamed("Milone0", "hi milone");
        assertNamed("Milone0", "hi miloen0");
        assertNamed("Milone0", "hi millone0");
        assertNamed("Klaus", "klas pls");
        assertNamed("xXDarkSlayerXx", "xdarkslayerx is good");
        assertNamed("Thunderstruck_99", "thunderstrck9");
    }

    @Test
    void tooManyMistakesAreAnotherWord() {
        assertNotNamed("Milone0", "hi milo");
        assertNotNamed("Milone0", "melon");
        assertNotNamed("Hans", "hand me that");
        assertNotNamed("Klaus", "claas");
        assertNotNamed("xXDarkSlayerXx", "dark");
    }

    @Test
    void ordinaryWordsAreNoShortName() {
        for (String message : new String[]{"i might go", "right", "a fight", "no light"}) {
            assertNotNamed("Night", message);
        }
        assertNotNamed("House", "mouse");
        assertNotNamed("Hunter", "punter");
        // A letter missing, too many or swapped is a typo all the same
        assertNamed("Night", "hi nigt");
        assertNamed("Night", "hi nightt");
        assertNamed("Hunter", "hi huntre");
        assertNamed("Hunters", "hi huntars");
    }

    @Test
    void aNameMayBeWrittenInSeveralWords() {
        assertNamed("Dark_Slayer", "dark slayer party?");
        assertNamed("Dark_Slayer", "hey darkslayer");
        assertNamed("Dark_Slayer", "hey dark slyer");
        assertNamed("ItsMeMario", "its me mario");
    }

    @Test
    void ordinaryWordsPutTogetherAreNoName() {
        assertNotNamed("Toby", "want to by it");
        assertNotNamed("Theone1", "you are the one");
    }

    @Test
    void namesOfUnderscoresHaveToBeExact() {
        assertNamed("___", "hi ___");
        assertNamed("a_b", "hi A_B");
        assertNotNamed("a_b", "ab");
        assertNamed("_Hans_", "hi hans");
    }

    @Test
    void nothingNamesNobody() {
        assertNotNamed("Milone0", "");
        assertNotNamed("Milone0", "?!");
        assertFalse(NameMention.isIn(null, "Milone0"));
        assertFalse(NameMention.isIn("hi", null));
        assertFalse(NameMention.isIn("hi", ""));
    }

    @Test
    void distanceCountsASwapOnce() {
        assertEquals(0, NameMention.distance("hans", "hans"));
        assertEquals(1, NameMention.distance("hnas", "hans"));
        assertEquals(3, NameMention.distance("kitten", "sitting"));
        assertEquals(4, NameMention.distance("", "hans"));
    }
}
