package tabstats.reward;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import tabstats.config.RewardKind;
import tabstats.config.RewardRanking;
import tabstats.util.ChatColor;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;

class RewardCardTest {
    private static RewardCard card(String json) {
        return RewardCard.of(new JsonParser().parse(json).getAsJsonObject());
    }

    private static final RewardCard DUST = card("{\"reward\":\"dust\",\"rarity\":\"LEGENDARY\",\"amount\":120}");
    private static final RewardCard BEDWARS = card("{\"reward\":\"coins\",\"gameType\":\"BEDWARS\",\"rarity\":\"COMMON\",\"amount\":5000}");
    private static final RewardCard LESS_BEDWARS = card("{\"reward\":\"tokens\",\"gameType\":\"BEDWARS\",\"rarity\":\"COMMON\",\"amount\":3000}");
    private static final RewardCard RARE_BEDWARS = card("{\"reward\":\"tokens\",\"gameType\":\"BEDWARS\",\"rarity\":\"RARE\",\"amount\":10}");
    private static final RewardCard UNKNOWN = card("{\"reward\":\"pet\",\"rarity\":\"MYTHIC\"}");

    private static int best(RewardRanking ranking, RewardCard... cards) {
        return RewardCard.best(Arrays.asList(cards), ranking);
    }

    @Test
    void theRankingDecidesThenTheRarityThenTheAmount() {
        RewardRanking ranking = new RewardRanking();
        assertEquals(1, best(ranking, DUST, BEDWARS, UNKNOWN));
        assertEquals(2, best(ranking, LESS_BEDWARS, BEDWARS, RARE_BEDWARS));
        assertEquals(1, best(ranking, LESS_BEDWARS, BEDWARS, UNKNOWN));
        assertEquals(1, best(ranking, UNKNOWN, DUST, UNKNOWN));

        while (ranking.placeOf(RewardKind.DUST) > 0) {
            ranking.moveUp(ranking.placeOf(RewardKind.DUST));
        }
        assertEquals(0, best(ranking, DUST, BEDWARS, UNKNOWN));
    }

    @Test
    void cardsAreNamedForTheChat() {
        assertEquals("5,000 Bed Wars Coins", ChatColor.stripColor(BEDWARS.describe()));
        assertEquals("1 Reward Token", ChatColor.stripColor(card("{\"reward\":\"adsense_token\",\"rarity\":\"RARE\",\"amount\":1}").describe()));
        assertEquals("Rubik's Cube (Housing Block)", ChatColor.stripColor(
                card("{\"reward\":\"housing_package\",\"rarity\":\"RARE\",\"package\":\"specialoccasion_reward_card_skull_rubik's_cube\"}").describe()));
        assertEquals("Suit Treasure Helmet", ChatColor.stripColor(
                card("{\"reward\":\"add_vanity\",\"rarity\":\"LEGENDARY\",\"key\":\"suit_treasure_helmet\"}").describe()));
        assertEquals("3 Mystery Box", ChatColor.stripColor(card("{\"reward\":\"mystery_box\",\"rarity\":\"EPIC\",\"intlist\":[3,4,5]}").describe()));
        assertEquals("Pet", ChatColor.stripColor(UNKNOWN.describe()));
        assertEquals("Unknown", ChatColor.stripColor(card("{}").describe()));
    }
}
