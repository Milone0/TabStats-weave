package tabstats.util;

import net.minecraft.util.BlockPos;

import java.util.ArrayList;
import java.util.Collection;
import java.util.List;

/**
 * Tells the beds of the teams from those a map has as decoration. The latter are never alone, and
 * never at a base, while the teams' are far apart.
 */
public final class TeamBeds {
    private static final int DECORATION_RADIUS = 5;

    private TeamBeds() {
    }

    /** @param beds one position per bed */
    public static List<BlockPos> among(Collection<BlockPos> beds) {
        List<BlockPos> teamBeds = new ArrayList<>();
        for (BlockPos bed : beds) {
            if (!hasNeighbour(bed, beds)) {
                teamBeds.add(bed);
            }
        }
        return teamBeds;
    }

    private static boolean hasNeighbour(BlockPos bed, Collection<BlockPos> beds) {
        for (BlockPos other : beds) {
            if (!other.equals(bed) && other.distanceSq(bed) <= DECORATION_RADIUS * DECORATION_RADIUS) {
                return true;
            }
        }
        return false;
    }
}
