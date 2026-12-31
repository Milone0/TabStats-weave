package tabstats.util;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class HypixelLocationTest {
    private static final String GAME =
            "{\"server\":\"mini121A\",\"gametype\":\"BEDWARS\",\"mode\":\"BEDWARS_EIGHT_ONE\",\"map\":\"Lighthouse\"}";
    private static final String PRE_GAME = "{\"server\":\"mini121A\",\"gametype\":\"BEDWARS\"}";
    private static final String GAME_LOBBY =
            "{\"server\":\"dynamiclobby12A\",\"gametype\":\"BEDWARS\",\"lobbyname\":\"bedwarslobby12\"}";
    private static final String MODE_LOBBY = "{\"server\":\"lobby3\",\"gametype\":\"DUELS\",\"mode\":\"LOBBY\"}";
    private static final String MAIN_LOBBY = "{\"server\":\"lobby7\",\"gametype\":\"MAIN\",\"lobbyname\":\"mainlobby7\"}";
    private static final String LIMBO = "{\"server\":\"limbo\"}";

    @BeforeEach
    void joinAWorld() {
        HypixelLocation.reset();
    }

    /** Answers the request the mod sent for the current world. */
    private static boolean answer(String json) {
        HypixelLocation.noteRequest(System.currentTimeMillis());
        return HypixelLocation.handleChatMessage(json);
    }

    @Test
    void theModsOwnAnswerIsHidden() {
        assertTrue(answer(GAME));
        assertTrue(HypixelLocation.handleChatMessage("§f" + GAME), "a late duplicate as well");
    }

    @Test
    void ordinaryChatIsLeftAlone() {
        HypixelLocation.noteRequest(System.currentTimeMillis());

        assertFalse(HypixelLocation.handleChatMessage("Hans: hello"));
        assertFalse(HypixelLocation.handleChatMessage("{\"not\":\"locraw\"}"));
        assertFalse(HypixelLocation.handleChatMessage("Hans: {\"server\":\"fake\"}"));
        assertFalse(HypixelLocation.handleChatMessage("{\"server\": broken"));
        assertFalse(HypixelLocation.handleChatMessage(null));
        assertFalse(HypixelLocation.inGame());
    }

    @Test
    void gamesAndPreGameLobbiesCount() {
        answer(GAME);
        assertTrue(HypixelLocation.inGame());

        answer(PRE_GAME);
        assertTrue(HypixelLocation.inGame(), "a pre-game lobby names no mode or map yet");
    }

    @Test
    void lobbiesDoNotCount() {
        answer(GAME_LOBBY);
        assertFalse(HypixelLocation.inGame());

        answer(MODE_LOBBY);
        assertFalse(HypixelLocation.inGame());

        answer(MAIN_LOBBY);
        assertFalse(HypixelLocation.inGame());

        answer(LIMBO);
        assertFalse(HypixelLocation.inGame());
    }

    @Test
    void anAnswerFromBeforeTheRequestBelongsToTheOldWorld() {
        assertTrue(HypixelLocation.handleChatMessage(GAME), "hidden all the same");
        assertFalse(HypixelLocation.inGame());
    }

    @Test
    void aNewWorldForgetsTheOldAnswer() {
        answer(GAME);
        HypixelLocation.reset();

        assertFalse(HypixelLocation.inGame());
    }

    @Test
    void theScoreboardDecidesOnceHypixelNeverAnswers() {
        long longAgo = System.currentTimeMillis() - 60_000L;
        HypixelLocation.noteRequest(longAgo);
        HypixelLocation.noteRequest(longAgo);
        assertFalse(HypixelLocation.gaveUp(), "one attempt is still left");
        assertFalse(HypixelLocation.inGame());

        HypixelLocation.noteRequest(longAgo);
        assertTrue(HypixelLocation.gaveUp());
        assertTrue(HypixelLocation.inGame());
    }

    @Test
    void aLocrawTypedByThePlayerShowsItsAnswer() {
        HypixelLocation.handleSentMessage(" /locraw ");

        assertFalse(answer(GAME), "the player asked, so the player sees it");
        assertTrue(HypixelLocation.inGame(), "and the mod reads it as well");
        assertTrue(answer(GAME), "the next one is the mod's own again");
    }

    @Test
    void otherCommandsDoNotOpenTheChat() {
        HypixelLocation.handleSentMessage("/locraw2");
        HypixelLocation.handleSentMessage("locraw");
        HypixelLocation.handleSentMessage(null);

        assertTrue(answer(GAME));
    }

    @Test
    void theTeamSizeComesFromTheMode() {
        assertEquals(1, HypixelLocation.teamSizeOf("BEDWARS_EIGHT_ONE"));
        assertEquals(2, HypixelLocation.teamSizeOf("BEDWARS_EIGHT_TWO"));
        assertEquals(2, HypixelLocation.teamSizeOf("BEDWARS_EIGHT_TWO_RUSH"));
        assertEquals(3, HypixelLocation.teamSizeOf("BEDWARS_FOUR_THREE"));
        assertEquals(4, HypixelLocation.teamSizeOf("BEDWARS_FOUR_FOUR"));
        assertEquals(4, HypixelLocation.teamSizeOf("BEDWARS_TWO_FOUR"));
        assertEquals(0, HypixelLocation.teamSizeOf("BEDWARS_CASTLE"));
        assertEquals(0, HypixelLocation.teamSizeOf("LOBBY"));
        assertEquals(0, HypixelLocation.teamSizeOf(null));
    }

    @Test
    void theNextGameIsOneOfTheSameMode() {
        assertEquals("/play bedwars_eight_one", HypixelLocation.playCommandFor("BEDWARS_EIGHT_ONE"));
        assertEquals("/play bedwars_eight_two", HypixelLocation.playCommandFor("BEDWARS_EIGHT_TWO"));
        assertEquals("/play bedwars_four_three", HypixelLocation.playCommandFor("BEDWARS_FOUR_THREE"));
        assertEquals("/play bedwars_four_four", HypixelLocation.playCommandFor("BEDWARS_FOUR_FOUR"));
        assertEquals("/play bedwars_two_four", HypixelLocation.playCommandFor("BEDWARS_TWO_FOUR"));
        assertEquals("/play duels_bridge_duel", HypixelLocation.playCommandFor("DUELS_BRIDGE_DUEL"));
        assertEquals("/play solo_normal", HypixelLocation.playCommandFor("solo_normal"));
        assertNull(HypixelLocation.playCommandFor(null));
    }

    @Test
    void theTeamSizeOfTheCurrentGame() {
        assertEquals(0, HypixelLocation.teamSize(), "unknown before the answer");
        answer(GAME);
        assertEquals(1, HypixelLocation.teamSize());
    }

    @Test
    void aGameThatDoesNotNameItsModeYetIsAskedAgain() {
        HypixelLocation.reset();
        HypixelLocation.noteRequest(1L);
        HypixelLocation.handleChatMessage("{\"server\":\"mini1A\",\"gametype\":\"BEDWARS\"}");
        assertTrue(HypixelLocation.lacksMode());

        HypixelLocation.handleChatMessage("{\"server\":\"mini1A\",\"gametype\":\"BEDWARS\",\"mode\":\"BEDWARS_EIGHT_TWO\"}");
        assertFalse(HypixelLocation.lacksMode());

        HypixelLocation.handleChatMessage("{\"server\":\"dyn1\",\"gametype\":\"BEDWARS\",\"lobbyname\":\"bedwarslobby1\"}");
        assertFalse(HypixelLocation.lacksMode(), "a lobby has none");
        assertTrue(HypixelLocation.inLobby());
        HypixelLocation.reset();
        assertFalse(HypixelLocation.inLobby(), "not known yet");
    }
}
