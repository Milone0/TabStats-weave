package tabstats.util;

import net.minecraft.util.BlockPos;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TeamBedsTest {
    private static final BlockPos RED = new BlockPos(-26, 66, -76);
    private static final BlockPos BLUE = new BlockPos(26, 66, -76);

    @Test
    void bedsNextToEachOtherAreDecorationAtAnyHeight() {
        // Blitzen, about as high as the teams' beds
        assertTeamBeds(new BlockPos(1, 75, -6), new BlockPos(1, 76, -6), new BlockPos(1, 75, 6), new BlockPos(1, 76, 6));
        // Airshow, far below the map
        assertTeamBeds(new BlockPos(0, 1, 1), new BlockPos(1, 1, 0), new BlockPos(-1, 1, 0), new BlockPos(0, 1, -1));
    }

    private static void assertTeamBeds(BlockPos... decoration) {
        List<BlockPos> beds = new ArrayList<>(Arrays.asList(decoration));
        beds.add(1, RED);
        beds.add(BLUE);
        assertEquals(Arrays.asList(RED, BLUE), TeamBeds.among(beds));
    }

    @Test
    void fiveBlocksAreCloseAndSixAreNot() {
        assertEquals(0, TeamBeds.among(Arrays.asList(new BlockPos(0, 70, 0), new BlockPos(5, 70, 0))).size());
        assertEquals(2, TeamBeds.among(Arrays.asList(new BlockPos(0, 70, 0), new BlockPos(6, 70, 0))).size());
    }
}
