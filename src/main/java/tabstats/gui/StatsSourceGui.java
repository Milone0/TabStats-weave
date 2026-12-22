package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.config.StatsSource;
import tabstats.playerapi.api.HypixelAPI;
import tabstats.util.ChatColor;

/**
 * Picks where stats come from - always exactly one source. A source's name opens its settings,
 * the button beside it makes it the one in use. Hypixel can only be used with a key it accepted.
 */
public class StatsSourceGui extends SourceListGui {
    public StatsSourceGui(GuiScreen parent) {
        super(parent);
    }

    private static StatsSource source(int row) {
        return StatsSource.values()[row];
    }

    @Override
    protected String title() {
        return "Stats Source";
    }

    @Override
    protected int rowCount() {
        return StatsSource.values().length;
    }

    @Override
    protected String rowName(int row) {
        return source(row).getDisplayName();
    }

    @Override
    protected boolean isOn(int row) {
        return ModConfig.getInstance().getStatsSource() == source(row);
    }

    @Override
    protected String toggleLabel(int row, boolean on) {
        return on ? ChatColor.GREEN + "In use" : "Use";
    }

    @Override
    protected void openSettings(int row) {
        GuiScreen settings = source(row) == StatsSource.HYPIXEL
                ? new HypixelApiKeyGui(this, false)
                : new BordicInfoGui(this);
        Minecraft.getMinecraft().displayGuiScreen(settings);
    }

    @Override
    protected void toggle(int row) {
        StatsSource source = source(row);
        if (ModConfig.getInstance().getStatsSource() == source) {
            // One source is always in use; another is picked by clicking its own button. Clicking
            // this one still says to stay with it, whatever a key check comes to
            PendingSwitches.cancel(StatsSource.HYPIXEL.getDisplayName());
            return;
        }

        if (source == StatsSource.BORDIC) {
            HypixelApiKeyGui.use(StatsSource.BORDIC);
            return;
        }

        turnOnChecked(row, source.getDisplayName(), () -> ModConfig.getInstance().getApiKey(),
                HypixelAPI::checkKey,
                () -> HypixelApiKeyGui.use(StatsSource.HYPIXEL),
                () -> Minecraft.getMinecraft().displayGuiScreen(new HypixelApiKeyGui(this, true)));
    }
}
