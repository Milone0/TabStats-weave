package tabstats.command;

import com.mojang.authlib.GameProfile;
import tabstats.TabStats;
import tabstats.listener.GuiOpenListener;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.StatWorld;
import tabstats.update.Updater;
import tabstats.util.ChatColor;
import tabstats.util.Gamemodes;
import tabstats.util.HypixelLocation;
import tabstats.util.HypixelServer;
import tabstats.util.OwnChat;
import tabstats.util.PlayerNames;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.weavemc.api.command.Command;

import java.util.Locale;
import java.util.UUID;

public class TabStatsCommand extends Command {
    /** A pre-game lobby has at most 16; more would only flood the chat. */
    private static final int MAX_LISTED_ENTRIES = 20;

    public TabStatsCommand() {
        super("tabstats", "ts");
    }

    /**
     * Weave passes the command name itself as args[0], so a bare "/tabstats" is length 1.
     */
    @Override
    public void execute(String[] args) {
        String sub = args.length > 1 ? args[1].toLowerCase(Locale.ROOT) : "";
        switch (sub) {
            case "where":
                printLocation();
                return;
            case "version":
            case "v":
                printVersion();
                return;
            case "checkupdate":
                Updater.checkUpdate();
                return;
            case "update":
                Updater.update();
                return;
            default:
                GuiOpenListener.requestGuiOpen();
        }
    }

    /** {@code /tabstats version} - the running version, and one that waits for a restart. */
    private void printVersion() {
        String message = ChatColor.GOLD + "[TabStats] " + ChatColor.GRAY + "version "
                + ChatColor.WHITE + Updater.currentVersion();
        String installed = Updater.installedVersion();
        if (installed != null) {
            message += ChatColor.GRAY + " | " + ChatColor.GREEN + installed + ChatColor.GRAY
                    + " installed, loads after a restart";
        }
        OwnChat.show(message);
    }

    /** {@code /tabstats where} - says why the mod is active here, or why it is not. */
    private void printLocation() {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc.thePlayer == null) {
            return;
        }

        if (!HypixelServer.isOnHypixel()) {
            OwnChat.show(ChatColor.GOLD + "[TabStats] " + ChatColor.GRAY
                    + "not on Hypixel | stats: " + ChatColor.RED + "off");
            return;
        }

        String gamemode = Gamemodes.resolveCurrent();
        String message = ChatColor.GOLD + "[TabStats] " + ChatColor.GRAY + "scoreboard: "
                + ChatColor.WHITE + (gamemode == null ? "no supported game" : gamemode)
                + ChatColor.GRAY + " | locraw: " + ChatColor.WHITE + HypixelLocation.describe()
                + ChatColor.GRAY + " | stats: "
                + (Gamemodes.inSupportedGame() ? ChatColor.GREEN + "on" : ChatColor.RED + "off");

        OwnChat.show(message);

        /*
         * Version 2 UUIDs are mostly NPCs on Hypixel, and each one costs an API call. If hardly
         * any of them turn out to have stats, they are not worth looking up at all.
         */
        TabStats tabStats = TabStats.getTabStats();
        StatWorld statWorld = tabStats == null ? null : tabStats.getStatWorld();
        if (statWorld != null) {
            OwnChat.show(ChatColor.GOLD + "[TabStats] " + ChatColor.GRAY
                    + "v2 UUID lookups: " + ChatColor.WHITE + statWorld.getV2Lookups()
                    + ChatColor.GRAY + ", with stats: " + ChatColor.WHITE + statWorld.getV2Hits());
            printTabEntries(mc, statWorld);
        }
    }

    /**
     * One line per tab entry with a player-like name: the UUID version, whether an entity exists
     * for it, and where TabStats stands with it. Says why a player is or is not drawn.
     */
    private void printTabEntries(Minecraft mc, StatWorld statWorld) {
        if (mc.thePlayer.sendQueue == null || mc.theWorld == null) {
            return;
        }

        int shown = 0;
        int skipped = 0;
        for (NetworkPlayerInfo info : mc.thePlayer.sendQueue.getPlayerInfoMap()) {
            GameProfile profile = info == null ? null : info.getGameProfile();
            if (profile == null || profile.getId() == null || !PlayerNames.isValid(profile.getName())) {
                skipped++;
                continue;
            }

            if (shown >= MAX_LISTED_ENTRIES) {
                skipped++;
                continue;
            }

            UUID uuid = profile.getId();
            HPlayer cached = statWorld.getPlayerByUUID(uuid);
            String state;
            if (cached == null) {
                state = statWorld.isLoading(uuid) ? ChatColor.YELLOW + "loading/no data" : ChatColor.RED + "not cached";
            } else if (cached.isNicked()) {
                state = ChatColor.GREEN + "nicked";
            } else {
                state = ChatColor.GREEN + (cached.hasGameData() ? "stats" : "no stats");
            }

            boolean entity = mc.theWorld.getPlayerEntityByUUID(uuid) != null;
            OwnChat.show(ChatColor.GRAY + " - " + ChatColor.WHITE + profile.getName()
                    + ChatColor.GRAY + " v" + uuid.version()
                    + " entity=" + (entity ? "yes" : "no") + " " + state);
            shown++;
        }

        OwnChat.show(ChatColor.GOLD + "[TabStats] " + ChatColor.GRAY
                + "tab entries listed: " + ChatColor.WHITE + shown + ChatColor.GRAY + ", other: " + ChatColor.WHITE + skipped);
    }
}
