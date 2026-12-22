package tabstats.gui;

import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.config.StatsSource;
import tabstats.playerapi.api.HypixelAPI;
import tabstats.playerapi.api.KeyCheck;
import tabstats.util.ChatColor;

/**
 * The Hypixel settings, reached from the Stats Source screen: the API key. Hypixel is picked as
 * the source in that list, and only with a key Hypixel accepted; a key it rejects, or a cleared
 * one, hands back to Bordic.
 */
public class HypixelApiKeyGui extends CheckedKeyGui {
    public HypixelApiKeyGui(GuiScreen parent, boolean useWhenValid) {
        super(parent, useWhenValid);
    }

    @Override
    protected String sourceName() {
        return StatsSource.HYPIXEL.getDisplayName();
    }

    @Override
    protected KeyCheck check(String key) {
        return HypixelAPI.checkKey(key);
    }

    @Override
    protected boolean isOn() {
        return ModConfig.getInstance().getStatsSource() == StatsSource.HYPIXEL;
    }

    @Override
    protected void turnOn() {
        use(StatsSource.HYPIXEL);
    }

    @Override
    protected void turnOff() {
        use(StatsSource.BORDIC);
    }

    @Override
    protected String onText() {
        return "Hypixel is the stats source";
    }

    @Override
    protected String[] infoLines() {
        return new String[]{
                ChatColor.WHITE + "Stats straight from Hypixel's own API.",
                ChatColor.GREEN + "+ " + ChatColor.GRAY + "Live and complete",
                ChatColor.GREEN + "+ " + ChatColor.GRAY + "Winstreaks (if shown), Duels per mode, titles",
                ChatColor.YELLOW + "Key: " + ChatColor.GRAY + "developer.hypixel.net, sign in,",
                ChatColor.GRAY + "  create a key"
        };
    }

    @Override
    protected String storedKey() {
        return ModConfig.getInstance().getApiKey().trim();
    }

    @Override
    protected String readStoredKey(ModConfig cfg) {
        return cfg.getApiKey();
    }

    @Override
    protected void storeKey(ModConfig cfg, String value) {
        cfg.setApiKey(value);
    }

    /**
     * Always stored, even when the source is already in effect: with the key cleared,
     * getStatsSource reports Bordic while "Hypixel" may still be stored - and a key typed in later
     * must not bring Hypixel back unchecked.
     */
    static void use(StatsSource source) {
        PendingSwitches.cancel(StatsSource.HYPIXEL.getDisplayName());
        ModConfig cfg = ModConfig.getInstance();
        StatsSource before = cfg.getStatsSource();
        cfg.setStatsSource(source);
        cfg.save();
        if (before != cfg.getStatsSource()) {
            triggerPlayerRefresh();
        }
    }
}
