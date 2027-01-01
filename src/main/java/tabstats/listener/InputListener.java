package tabstats.listener;

import tabstats.TabStats;
import tabstats.render.StatsTab;
import net.minecraft.client.Minecraft;
import tabstats.event.MouseEvent;
import tabstats.event.SubscribeEvent;

public class InputListener {

    @SubscribeEvent
    public void onMouse(MouseEvent event) {
        if (event.getDWheel() == 0) {
            return;
        }

        if (!TabStats.isActive()) {
            return;
        }

        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }

        if (!mc.gameSettings.keyBindPlayerList.isKeyDown() || mc.currentScreen != null) {
            return;
        }

        GameOverlayListener overlayListener = TabStats.getTabStats().getGameOverlayListener();
        if (overlayListener == null) {
            return;
        }

        StatsTab statsTab = overlayListener.getStatsTab();
        if (statsTab == null) {
            return;
        }

        // A scroll that moved the list must not also switch the hotbar slot
        if (statsTab.handleMouseWheel(event.getDWheel())) {
            event.setCancelled(true);
        }
    }
}
