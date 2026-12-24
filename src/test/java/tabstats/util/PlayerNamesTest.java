package tabstats.util;

import org.junit.jupiter.api.Test;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class PlayerNamesTest {
    private static final UUID ACCOUNT = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID BOT = UUID.fromString("33333333-3333-2333-8333-333333333333");

    @Test
    void onlyARealAccountMayHaveAShortName() {
        assertTrue(PlayerNames.isValid("Hi", ACCOUNT));
        assertTrue(PlayerNames.isValid("x", ACCOUNT));
        assertFalse(PlayerNames.isValid("", ACCOUNT));
        assertFalse(PlayerNames.isValid("a b", ACCOUNT));
        assertFalse(PlayerNames.isValid("Hi", BOT));
        assertTrue(PlayerNames.isValid("Hans", BOT));
        assertFalse(PlayerNames.isValid("Hi"), "a word in the chat");
        assertTrue(PlayerNames.isValidAccount("Hi"), "typed in a command");
    }

    @Test
    void aVersionOneUuidIsANick() {
        assertTrue(PlayerNames.isNick(UUID.fromString("33333333-3333-1333-8333-333333333333")));
        assertFalse(PlayerNames.isNick(ACCOUNT));
        assertFalse(PlayerNames.isNick(BOT));
    }
}
