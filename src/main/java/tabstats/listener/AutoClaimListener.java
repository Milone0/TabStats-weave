package tabstats.listener;

import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;
import tabstats.reward.AutoClaim;
import tabstats.util.Log;

/** Keeps {@link AutoClaim} going; the chat lines it needs come from the {@link ChatListener}. */
public class AutoClaimListener {
    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        try {
            AutoClaim.get().tick(System.currentTimeMillis());
        } catch (RuntimeException ex) {
            Log.warn("Could not follow the menu of the Delivery Man", ex);
        }
    }
}
