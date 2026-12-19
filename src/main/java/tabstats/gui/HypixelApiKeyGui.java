package tabstats.gui;

import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.config.StatsSource;
import tabstats.playerapi.api.HypixelAPI;
import tabstats.util.ChatColor;
import tabstats.util.Handler;

/**
 * The Hypixel API key, reached from the Stats Source screen. Saving checks the key with Hypixel,
 * and only a key Hypixel accepts makes Hypixel the stats source.
 */
public class HypixelApiKeyGui extends AbstractApiKeyGui {
    /** What became of the last Save or Clear on this screen; null until there was one. */
    private String status;
    /** Counts checks, so the answer to an older one cannot overwrite a newer one. */
    private int checkGeneration;

    public HypixelApiKeyGui(GuiScreen parent) {
        super(parent);
    }

    @Override
    protected String getScreenTitle() {
        return "Hypixel API";
    }

    @Override
    protected String readStoredKey(ModConfig cfg) {
        return cfg.getApiKey();
    }

    @Override
    protected void storeKey(ModConfig cfg, String value) {
        cfg.setApiKey(value);
    }

    @Override
    protected String saveLabel() {
        return "Save & Use";
    }

    @Override
    protected String statusLine() {
        if (this.status != null) {
            return this.status;
        }

        ModConfig cfg = ModConfig.getInstance();
        if (cfg.getStatsSource() == StatsSource.HYPIXEL) {
            return ChatColor.GREEN + "Hypixel is the stats source";
        }

        if (cfg.getApiKey().trim().isEmpty()) {
            return ChatColor.GRAY + "Get a key at developer.hypixel.net";
        }

        return ChatColor.YELLOW + "Key saved, but not in use - Save & Use checks it";
    }

    @Override
    protected void afterSave(String key, boolean changed) {
        int generation = ++this.checkGeneration;
        if (key.isEmpty()) {
            useBordic();
            this.status = ChatColor.GRAY + "No key - Bordic stays the stats source";
            return;
        }

        this.status = ChatColor.GRAY + "Checking the key with Hypixel...";
        Handler.asExecutor(() -> {
            HypixelAPI.KeyCheck result = HypixelAPI.checkKey(key);
            Handler.onClientThread(() -> applyCheck(generation, key, result));
        });
    }

    @Override
    protected void afterClear() {
        this.checkGeneration++;
        useBordic();
        this.status = ChatColor.GRAY + "Key removed - Bordic is the stats source";
    }

    private void applyCheck(int generation, String key, HypixelAPI.KeyCheck result) {
        ModConfig cfg = ModConfig.getInstance();
        // A later Save or Clear, or a key changed since, makes this answer moot
        if (generation != this.checkGeneration || !key.equals(cfg.getApiKey().trim())) {
            return;
        }

        switch (result) {
            case VALID:
                if (cfg.getStatsSource() != StatsSource.HYPIXEL) {
                    cfg.setStatsSource(StatsSource.HYPIXEL);
                    cfg.save();
                    triggerPlayerRefresh();
                }
                this.status = ChatColor.GREEN + "Key works - Hypixel is now the stats source";
                break;
            case INVALID:
                useBordic();
                this.status = ChatColor.RED + "Hypixel rejected this key - Bordic stays the stats source";
                break;
            default:
                this.status = ChatColor.RED + "Could not reach Hypixel - try again in a moment";
                break;
        }
    }

    /**
     * Always stored, even when Bordic is already in effect: with the key cleared, getStatsSource
     * reports Bordic while "Hypixel" may still be stored - and a key typed in later must not bring
     * Hypixel back unchecked.
     */
    private static void useBordic() {
        ModConfig cfg = ModConfig.getInstance();
        boolean wasHypixel = cfg.getStatsSource() == StatsSource.HYPIXEL;
        cfg.setStatsSource(StatsSource.BORDIC);
        cfg.save();
        if (wasHypixel) {
            triggerPlayerRefresh();
        }
    }
}
