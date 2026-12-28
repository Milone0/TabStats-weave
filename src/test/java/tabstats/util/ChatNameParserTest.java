package tabstats.util;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ChatNameParserTest {
    private static final String BAR = "▬▬▬▬▬▬▬▬▬▬▬▬";

    private static void assertReveal(ChatNameParser.Kind kind, String name, String line) {
        ChatNameParser.Reveal reveal = ChatNameParser.parse(line);
        assertNotNull(reveal, line);
        assertEquals(kind, reveal.getKind(), line);
        assertEquals(name, reveal.getName(), line);
    }

    @Test
    void aChatLineRevealsItsSender() {
        assertReveal(ChatNameParser.Kind.REVEAL, "Hans", "§7Hans§7: hello");
        assertReveal(ChatNameParser.Kind.REVEAL, "Klaus_99", "§b[MVP§c+§b] Klaus_99§f: gg");
    }

    /** The mod's own lines, which once made a player out of "Scoreboard" (logged 2026-11-24 and -30). */
    @Test
    void theModsOwnLabelsAreNoPlayers() {
        assertNull(ChatNameParser.parse("§6[TabStats] §7scoreboard: §fBEDWARS§7 | locraw: §fserver=mini192BA"));
        assertNull(ChatNameParser.parse("§7  Stats: §8bblr, finals, fkdr"));
        assertNull(ChatNameParser.parse("§6[BW] §7Usage:"));
    }

    @Test
    void levelAndGuildTagsAreNotTheName() {
        assertReveal(ChatNameParser.Kind.REVEAL, "Hans", "[123✫] [VIP] Hans [GUILD]: hi");
    }

    /** As logged in Duels lobbies, and with stars in other brackets. */
    @Test
    void aRankVouchesForTheNameBehindIt() {
        assertReveal(ChatNameParser.Kind.REVEAL, "Hans", "§8Sumo Rookie IV §b[MVP§c+§b] Hans§f: hi");
        assertReveal(ChatNameParser.Kind.REVEAL, "Hans", "§7«§b1319§3✫§7»§r §b[MVP§0++§b] Hans§f: hi");
        assertReveal(ChatNameParser.Kind.REVEAL, "Hans", "Iron II [VIP] Hans [GUILD]: hi");
        assertNull(ChatNameParser.parse("* From [MVP++] Hans: hi"));
        assertNull(ChatNameParser.parse("[MVP+] Hans and Klaus: hi"));
        assertNull(ChatNameParser.parse("Party > [MVP+] Hans: hi"));
    }

    @Test
    void onlyTheFirstColonSplitsSenderFromMessage() {
        assertReveal(ChatNameParser.Kind.REVEAL, "Hans", "Hans: look: a colon");
        assertEquals("look: a colon", ChatNameParser.parse("§7Hans§7: look: a colon").getMessage());
    }

    @Test
    void sendersOutsideTheLobbyAreIgnored() {
        assertNull(ChatNameParser.parse("§9Party §8> §b[MVP+] Hans§f: hello"));
        assertNull(ChatNameParser.parse("Guild > Hans [Officer]: hello"));
        assertNull(ChatNameParser.parse("From [VIP] Hans: hello"));
        assertNull(ChatNameParser.parse("To Hans: hello"));
    }

    @Test
    void serverLabelsAndNpcsAreNotPlayers() {
        assertNull(ChatNameParser.parse("Store: store.hypixel.net"));
        assertNull(ChatNameParser.parse("ONLINE: Hans, Klaus"), "the answer to /who");
        assertNull(ChatNameParser.parse("        §f§lOpponent: §7Hans"));
        assertNull(ChatNameParser.parse("[NPC] Dave: Welcome!"));
        assertNull(ChatNameParser.parse("Bed Wars: something happened"));
    }

    @Test
    void whatIsNotShapedLikeANameIsNotOne() {
        assertNull(ChatNameParser.parse("ab: too short"));
        assertNull(ChatNameParser.parse("ThisNameIsFarTooLong: hello"));
        assertNull(ChatNameParser.parse("no colon here"));
        assertNull(ChatNameParser.parse(": starts with the colon"));
        assertNull(ChatNameParser.parse("Hans has joined (3/16)!"));
    }

    @Test
    void emptyLinesSayNothing() {
        assertNull(ChatNameParser.parse(null));
        assertNull(ChatNameParser.parse(""));
        assertNull(ChatNameParser.parse("§r   §r"));
    }

    @Test
    void aQuitLineHidesThePlayerAgain() {
        assertReveal(ChatNameParser.Kind.HIDE, "Hans", "§7Hans §ehas quit!");
        assertReveal(ChatNameParser.Kind.HIDE, "Hans", "[MVP+] Hans has quit!");
        assertNull(ChatNameParser.parse("Two Words has quit!"));
    }

    @Test
    void theBannerBarIsRecognisedButNamesNobody() {
        assertTrue(ChatNameParser.isBannerBar("§a§l" + BAR));
        assertTrue(ChatNameParser.isBannerBar("  " + BAR + "  "));
        assertFalse(ChatNameParser.isBannerBar("▬▬▬"));
        assertFalse(ChatNameParser.isBannerBar(null));
        assertNull(ChatNameParser.parse("§a§l" + BAR));
    }
}
