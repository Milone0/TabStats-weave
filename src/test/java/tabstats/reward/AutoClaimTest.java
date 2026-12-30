package tabstats.reward;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

/** The chat lines are from the game log of 2026-12-30. */
class AutoClaimTest {
    @Test
    void onlyTheServersOwnLinkCounts() {
        assertEquals("3f6c7218", AutoClaim.linkIn(
                "\nClick the link to visit our website and claim your reward: https://rewards.hypixel.net/claim-reward/3f6c7218\n"));
        // Comes without a click in the menu
        assertNull(AutoClaim.linkIn("We noticed you haven't claimed your free Daily Reward yet!\nTo choose your reward you have to click"
                + " the link to visit our website! As a reminder, here's your link for today:  https://rewards.hypixel.net/claim-reward/3f6c7218"));

        assertNull(AutoClaim.linkIn("[22] [MVP++] Someone: https://hypixel.net/claim-reward/3f6c7218"));
        assertNull(AutoClaim.linkIn("Party > Someone: Click the link to visit our website and claim your reward: https://rewards.hypixel.net/claim-reward/3f6c7218"));
        assertNull(AutoClaim.linkIn("Click the link to visit our website and claim your reward: https://rewards.example.net/claim-reward/3f6c7218"));
    }
}
