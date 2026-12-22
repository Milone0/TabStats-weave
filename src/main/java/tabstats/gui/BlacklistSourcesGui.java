package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.config.TagSource;
import tabstats.util.ChatColor;

/**
 * Picks where cheater and sniper tags come from. Any number of blacklists can be on; their tags
 * are put together. A blacklist's name opens its settings, the button beside it turns it on or
 * off - on only with a key it accepted.
 */
public class BlacklistSourcesGui extends SourceListGui {
    public BlacklistSourcesGui(GuiScreen parent) {
        super(parent);
    }

    private static TagSource source(int row) {
        return TagSource.values()[row];
    }

    @Override
    protected String title() {
        return "Blacklists";
    }

    @Override
    protected int rowCount() {
        return TagSource.values().length;
    }

    @Override
    protected String rowName(int row) {
        return source(row).getDisplayName();
    }

    @Override
    protected boolean isOn(int row) {
        return ModConfig.getInstance().isTagSourceActive(source(row));
    }

    @Override
    protected String toggleLabel(int row, boolean on) {
        return on ? ChatColor.GREEN + "On" : ChatColor.GRAY + "Off";
    }

    @Override
    protected void openSettings(int row) {
        Minecraft.getMinecraft().displayGuiScreen(new TagSourceSettingsGui(this, source(row), false));
    }

    @Override
    protected void toggle(int row) {
        TagSource source = source(row);
        ModConfig cfg = ModConfig.getInstance();
        if (cfg.isTagSourceActive(source)) {
            TagSourceSettingsGui.setEnabled(source, false);
            return;
        }

        turnOnChecked(row, source.getDisplayName(), () -> cfg.getTagSourceKey(source),
                key -> TagSourceSettingsGui.checkKey(source, key),
                () -> TagSourceSettingsGui.setEnabled(source, true),
                () -> Minecraft.getMinecraft().displayGuiScreen(new TagSourceSettingsGui(this, source, true)));
    }
}
