package tabstats.util;

import com.google.gson.JsonParser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BedwarsMapsTest {
    @AfterEach
    void builtInMapsOnly() {
        BedwarsMaps.reset();
    }

    private static int update(String json) {
        return BedwarsMaps.update(new JsonParser().parse(json.replace('\'', '"')).getAsJsonArray());
    }

    @Test
    void thePageAddsMapsAndTheirSpeed() {
        int before = BedwarsMaps.list().names().size();
        assertEquals(4, update("[{'name':'New One','mode':'Solos/Doubles','gen':'[COLOR=rgb(41, 105, 176)]Slow Iron[/COLOR]'},"
                + "{'name':'New Two (Lotus)','mode':'Solos/Doubles','gen':'[COLOR=x]Slow [/COLOR][COLOR=y](Solos)[/COLOR], Medium (Doubles)'},"
                + "{'name':'New Three','mode':'3s/4s','gen':'Fast Iron'},"
                + "{'name':'SKY RISE','mode':'Solos/Doubles','gen':'None'}]"));
        assertEquals(before + 3, BedwarsMaps.list().names().size());
        assertTrue(BedwarsMaps.isSlow("New One", "BEDWARS_EIGHT_TWO"));
        assertTrue(BedwarsMaps.isSlow("New Two", "BEDWARS_EIGHT_ONE"));
        assertFalse(BedwarsMaps.isSlow("New Two", "BEDWARS_EIGHT_TWO"));
        assertTrue(BedwarsMaps.list().isFor("New Three", "3s & 4s"));
        assertTrue(BedwarsMaps.list().names().contains("Sky Rise"), "the spelling stays");
    }

    @Test
    void thePageCorrectsASpeedButNotWithoutNamingOne() {
        update("[{'name':'Airshow','mode':'Solos/Doubles','gen':' Fast Iron (previously slow)'},"
                + "{'name':'Amazon','mode':'Solos/Doubles','gen':'None'},{'name':'Crypt','mode':'Solos/Doubles'}]");
        assertFalse(BedwarsMaps.isSlow("Airshow"));
        assertTrue(BedwarsMaps.isSlow("Amazon"));
        assertTrue(BedwarsMaps.isSlow("Crypt"));
    }

    @Test
    void whatCannotBeReadIsSkipped() {
        int before = BedwarsMaps.list().names().size();
        assertEquals(0, update("[1,null,{},{'name':null,'mode':'3s/4s'},{'name':['x'],'mode':'3s/4s'},{'name':'Castle One','mode':'Castle'},"
                + "{'name':'\u00a7cRed','mode':'3s/4s'},{'name':'A name that is far too long for any button','mode':'3s/4s'}]"));
        assertEquals(before, BedwarsMaps.list().names().size());
    }

    @Test
    void someMapsAreSlowInSoloAndDoubles() {
        assertTrue(BedwarsMaps.isSlow("Airshow", "BEDWARS_EIGHT_ONE"));
        assertTrue(BedwarsMaps.isSlow("Airshow", "BEDWARS_EIGHT_TWO"));
        assertFalse(BedwarsMaps.isSlow("Sky Rise", "BEDWARS_EIGHT_TWO"));
    }

    @Test
    void someAreSlowInSoloOnly() {
        assertTrue(BedwarsMaps.isSlow("Lotus", "BEDWARS_EIGHT_ONE"));
        assertFalse(BedwarsMaps.isSlow("Lotus", "BEDWARS_EIGHT_TWO"));
    }

    @Test
    void noneIsInOtherModes() {
        assertFalse(BedwarsMaps.isSlow("Airshow", "BEDWARS_FOUR_FOUR"));
        assertFalse(BedwarsMaps.isSlow("Airshow", "BEDWARS_EIGHT_TWO_RUSH"));
        assertFalse(BedwarsMaps.isSlow("Airshow", "solo_normal"));
        assertFalse(BedwarsMaps.isSlow("Airshow", null));
        assertFalse(BedwarsMaps.isSlow(null, "BEDWARS_EIGHT_TWO"));
    }

    @Test
    void everySlowMapIsOnTheListForSoloAndDoubles() {
        int slow = 0;
        for (String name : BedwarsMaps.list().names()) {
            if (BedwarsMaps.isSlow(name) || BedwarsMaps.isSlowInSoloOnly(name)) {
                assertTrue(BedwarsMaps.list().isFor(name, "Solo & Doubles"), name);
                slow++;
            }
        }
        assertEquals(20, slow);
    }
}
