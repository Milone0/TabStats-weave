package tabstats.util;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;

/** What the server's tab list says about a player. Call on the client thread. */
public final class TabList {
    private TabList() {
    }

    /** Whether the tab lists a player under this name, in any case. */
    public static boolean lists(String name) {
        Minecraft mc = Minecraft.getMinecraft();
        if (name == null || mc.thePlayer == null || mc.thePlayer.sendQueue == null) {
            return false;
        }

        for (NetworkPlayerInfo info : mc.thePlayer.sendQueue.getPlayerInfoMap()) {
            GameProfile profile = info == null ? null : info.getGameProfile();
            if (profile != null && name.equalsIgnoreCase(profile.getName())) {
                return true;
            }
        }

        return false;
    }
}
