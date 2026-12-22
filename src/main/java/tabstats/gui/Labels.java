package tabstats.gui;

import tabstats.util.ChatColor;

/** The states buttons show, worded and coloured the same on every screen. */
final class Labels {
    private Labels() {
    }

    static String onOff(boolean on) {
        return on ? ChatColor.GREEN + "On" : ChatColor.RED + "Off";
    }

    static String enabled(boolean enabled) {
        return enabled ? ChatColor.GREEN + "Enabled" : ChatColor.RED + "Disabled";
    }
}
