package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.config.ShoutSettings;
import tabstats.util.ChatColor;
import tabstats.util.Gamemodes;

/**
 * Settings for {@code /bw shout} and the same of the other gamemodes: whether it runs by itself at the start of a
 * game, and the rules that make a player "good".
 */
public class ShoutSettingsGui extends RulesGui {
    private static final int ID_AUTO = 1;
    private static final int ID_OWN_TEAM = 2;
    private static final int ID_AUTO_SOLO = 6;
    private static final int ID_AUTO_WHO = 7;
    private static final int ID_AUTO_TAGS = 8;

    private GuiButton soloButton;
    private GuiButton tagsButton;
    private GuiButton ownTeamButton;

    public ShoutSettingsGui(GuiScreen parent) {
        super(parent, "Shout Settings", 4);
    }

    @Override
    ShoutSettings rules() {
        return ModConfig.getInstance().getShoutSettings();
    }

    @Override
    void addButtons() {
        ShoutSettings settings = rules();
        addLeft(ID_AUTO, 0, autoLabel(settings));
        this.soloButton = addRight(ID_AUTO_SOLO, 0, soloLabel(settings));
        addLeft(ID_AUTO_WHO, 1, whoLabel(settings.isAutoTaggedOnly()));
        this.tagsButton = addRight(ID_AUTO_TAGS, 1, "Which tags...");
        this.ownTeamButton = addLeft(ID_OWN_TEAM, 2, ownTeamLabel(settings));
        addMatch(2);
        addFlagged();
    }

    @Override
    boolean press(GuiButton button) {
        ShoutSettings settings = rules();
        switch (button.id) {
            case ID_AUTO:
                settings.setAutoShout(!settings.isAutoShout());
                button.displayString = autoLabel(settings);
                return true;
            case ID_AUTO_SOLO:
                settings.setAutoShoutInSolo(!settings.isAutoShoutInSolo());
                button.displayString = soloLabel(settings);
                return true;
            case ID_AUTO_WHO:
                settings.setAutoTaggedOnly(!settings.isAutoTaggedOnly());
                button.displayString = whoLabel(settings.isAutoTaggedOnly());
                return true;
            case ID_OWN_TEAM:
                settings.setIncludeOwnTeam(!settings.isIncludeOwnTeam());
                button.displayString = ownTeamLabel(settings);
                return true;
            case ID_AUTO_TAGS:
                Minecraft.getMinecraft().displayGuiScreen(new RuleTagsGui(this, settings, "Auto Shout Tags",
                        "Players with one of these tags are reported:"));
                return false;
            default:
                return false;
        }
    }

    /** Up to the button for tagged players alone, also while auto shout is off. The rules still count for a shout typed in. */
    @Override
    boolean rulesHidden() {
        return rules().isAutoTaggedOnly();
    }

    @Override
    void showWhatMatters() {
        super.showWhatMatters();
        this.soloButton.enabled = rules().isAutoShout();
        this.tagsButton.enabled = rules().isAutoTaggedOnly();
        fillRow(this.ownTeamButton, rulesHidden());
    }

    @Override
    String hint(String gamemode) {
        return "A good " + Gamemodes.pretty(gamemode) + " player reaches at least (empty = no rule):";
    }

    private static String autoLabel(ShoutSettings settings) {
        return "Auto shout: " + Labels.onOff(settings.isAutoShout());
    }

    private static String soloLabel(ShoutSettings settings) {
        return "In Solo: " + Labels.onOff(settings.isAutoShoutInSolo());
    }

    private static String ownTeamLabel(ShoutSettings settings) {
        return "Own team: " + (settings.isIncludeOwnTeam() ? ChatColor.GREEN + "Included" : ChatColor.RED + "Left out");
    }

    @Override
    String alwaysLabel() {
        return "Always shown";
    }
}
