package tabstats.playerapi;

import org.junit.jupiter.api.Test;

import java.util.Collections;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

class StatWorldTest {
    private static final UUID HANS = UUID.fromString("11111111-1111-4111-8111-111111111111");
    private static final UUID KLAUS = UUID.fromString("22222222-2222-4222-8222-222222222222");

    private final StatWorld world = new StatWorld();

    @Test
    void aReloadedPlayerLeavesNoAliasOfTheOldStatsBehind() {
        // Known by an extra name, as by the display name of an earlier game
        HPlayer old = new HPlayer(HANS, "OldHans");
        HPlayer fresh = new HPlayer(HANS, "Hans");
        this.world.addPlayer(HANS, old);
        this.world.addPlayer(HANS, fresh);

        assertNull(this.world.getPlayerByName("OldHans"));
        assertSame(fresh, this.world.getPlayerByName("Hans"));
    }

    @Test
    void aReloadUnderTheSameNameKeepsTheName() {
        HPlayer fresh = new HPlayer(HANS, "Hans");
        this.world.addPlayer(HANS, new HPlayer(HANS, "Hans"));
        this.world.addPlayer(HANS, fresh);

        assertSame(fresh, this.world.getPlayerByName("hans"));
    }

    @Test
    void addingTheSamePlayerAgainKeepsTheirAlias() {
        HPlayer hans = new HPlayer(HANS, "Hans");
        this.world.addPlayer(HANS, hans);
        this.world.addPlayer(HANS, hans);

        assertSame(hans, this.world.getPlayerByName("Hans"));
    }

    @Test
    void onlyThePlayersToKeepSurviveTheCleanUp() {
        HPlayer hans = new HPlayer(HANS, "Hans");
        this.world.addPlayer(HANS, hans);
        this.world.addPlayer(KLAUS, new HPlayer(KLAUS, "Klaus"));

        this.world.retainPlayers(Collections.singleton(HANS));

        assertSame(hans, this.world.getPlayerByUUID(HANS));
        assertNull(this.world.getPlayerByUUID(KLAUS));
        assertNull(this.world.getPlayerByName("Klaus"));
    }
}
