package tabstats.listener;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.world.WorldSettings;
import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;
import tabstats.TabStats;
import tabstats.util.Encounters;
import tabstats.util.Gamemodes;
import tabstats.util.LobbyParties;
import tabstats.util.SessionStats;

/**
 * Notes who is in the player's games, for the {@code SEEN} column. It keeps looking for the whole
 * game, since not everyone has to be in the tab list right at the start.
 */
public class EncounterListener {
    /** Walking the whole tab list every tick would be wasted. */
    private static final int CHECK_EVERY_TICKS = 20;

    private int ticks;

    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        Minecraft mc = Minecraft.getMinecraft();
        Encounters encounters = Encounters.get();
        long now = System.currentTimeMillis();
        encounters.enterWorld(mc.theWorld, now);
        LobbyParties.get().enterWorld(mc.theWorld);
        if (LobbyParties.get().isWaiting()) {
            encounters.waiting();
        }

        if (mc.thePlayer == null || ++this.ticks % CHECK_EVERY_TICKS != 0 || !encounters.isMeeting(now)
                || !TabStats.isActive() || !Gamemodes.inSupportedGame()) {
            return;
        }

        for (NetworkPlayerInfo info : TabStats.getTabStats().getGameOverlayListener().getStatsTab().listedPlayers()) {
            GameProfile profile = info.getGameProfile();
            if (!SessionStats.isSelf(profile) && info.getGameType() != WorldSettings.GameType.SPECTATOR) {
                encounters.meet(profile.getId(), profile.getName(), now);
            }
        }
    }
}
