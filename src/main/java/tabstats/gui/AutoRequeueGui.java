package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.config.RequeueSettings;
import tabstats.util.Gamemodes;

/** Settings for auto requeue: whether it is on, and which players a pre-game lobby is left for. */
public class AutoRequeueGui extends RulesGui {
    private static final int ID_AUTO = 1;
    private static final int ID_WHO = 2;
    private static final int ID_TAGS = 6;

    private GuiButton tagsButton;

    public AutoRequeueGui(GuiScreen parent) {
        super(parent, "Auto Requeue", 3);
    }

    @Override
    RequeueSettings rules() {
        return ModConfig.getInstance().getRequeueSettings();
    }

    @Override
    void addButtons() {
        RequeueSettings settings = rules();
        addLeft(ID_AUTO, 0, autoLabel(settings));
        addRight(ID_WHO, 0, whoLabel(settings.isTaggedOnly()));
        this.tagsButton = addLeft(ID_TAGS, 1, "Which tags...");
        addMatch(1);
        addFlagged();
    }

    @Override
    boolean press(GuiButton button) {
        RequeueSettings settings = rules();
        switch (button.id) {
            case ID_AUTO:
                settings.setEnabled(!settings.isEnabled());
                button.displayString = autoLabel(settings);
                return true;
            case ID_WHO:
                settings.setTaggedOnly(!settings.isTaggedOnly());
                button.displayString = whoLabel(settings.isTaggedOnly());
                return true;
            case ID_TAGS:
                Minecraft.getMinecraft().displayGuiScreen(new RuleTagsGui(this, settings, "Auto Requeue Tags",
                        "A lobby is left for players with one of these tags:"));
                return false;
            default:
                return false;
        }
    }

    @Override
    boolean rulesHidden() {
        return rules().isTaggedOnly();
    }

    @Override
    void showWhatMatters() {
        super.showWhatMatters();
        this.tagsButton.enabled = rules().isTaggedOnly();
        fillRow(this.tagsButton, rulesHidden());
    }

    @Override
    String hint(String gamemode) {
        return "Leave a " + Gamemodes.pretty(gamemode) + " lobby for (empty = no rule):";
    }

    private static String autoLabel(RequeueSettings settings) {
        return "Requeue: " + Labels.onOff(settings.isEnabled());
    }

    @Override
    String alwaysLabel() {
        return "Always leave";
    }
}
