package tabstats.gui;

import tabstats.util.ChatColor;

import java.util.Arrays;
import java.util.List;

/** The states buttons show, worded and coloured the same on every screen. */
final class Labels {
    private Labels() {
    }

    static String onOff(boolean on) {
        return on ? ChatColor.GREEN + "On" : ChatColor.RED + "Off";
    }

    /** What the mouse shows over a stat that is grayed out because the source in use lacks it. */
    static List<String> lacking(String stat) {
        return Arrays.asList(stat + " does not work with Bordic", ChatColor.GRAY + "Needs the Hypixel API as stats source");
    }

    static String enabled(boolean enabled) {
        return enabled ? ChatColor.GREEN + "Enabled" : ChatColor.RED + "Disabled";
    }
}
