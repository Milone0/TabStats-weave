package tabstats.playerapi.api.games.duels;

import org.junit.jupiter.api.Test;
import tabstats.util.ChatColor;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DuelsTitleTest {
    private static String shown(String title) {
        return ChatColor.stripColor(DuelsUtil.getFormattedTitle(title));
    }

    @Test
    void theTierIsTheOneInTheTitle() {
        assertEquals("Parkour Rookie", shown("cosmetictitle_rookie_parkour"));
        assertEquals("Overall Godlike", shown("cosmetictitle_godlike_all_modes"));
        assertEquals("No-Debuff Gold", shown("cosmetictitle_gold_no_debuff"));
        assertTrue(DuelsUtil.getFormattedTitle("cosmetictitle_gold_sumo").startsWith(ChatColor.GOLD.toString()));
    }

    @Test
    void theMastersAreToldApart() {
        assertEquals("Sumo Master", shown("cosmetictitle_master_sumo"));
        assertEquals("Sumo Grandmaster", shown("cosmetictitle_grandmaster_sumo"));
        assertEquals("Sumo World Master", shown("cosmetictitle_world_master_sumo"));
        assertEquals("Sumo World's Best", shown("cosmetictitle_worlds_best_sumo"));
    }

    @Test
    void anUnknownTitleIsShownAsItIs() {
        assertEquals("Gold Newmode", shown("cosmetictitle_gold_newmode"));
        assertEquals("Tryhard", shown("cosmetictitle_tryhard"));
        assertEquals("", shown(""));
    }
}
