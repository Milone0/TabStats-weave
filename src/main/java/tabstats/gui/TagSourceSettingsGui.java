package tabstats.gui;

import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.config.TagSource;
import tabstats.playerapi.api.BlacklistTags;
import tabstats.playerapi.api.KeyCheck;
import tabstats.playerapi.api.UrchinAPI;
import tabstats.playerapi.api.XadiaAPI;
import tabstats.util.ChatColor;

/** The settings of one blacklist: its key, and for Xadia whether only verified tags count. */
public class TagSourceSettingsGui extends CheckedKeyGui {
    private static final int ID_XADIA_VERIFIED = 10;

    private final TagSource source;

    public TagSourceSettingsGui(GuiScreen parent, TagSource source, boolean turnOnWhenValid) {
        super(parent, turnOnWhenValid);
        this.source = source;
    }

    @Override
    protected String sourceName() {
        return this.source.getDisplayName();
    }

    @Override
    protected KeyCheck check(String key) {
        return checkKey(this.source, key);
    }

    static KeyCheck checkKey(TagSource source, String key) {
        return source == TagSource.XADIA ? XadiaAPI.checkKey(key) : UrchinAPI.checkKey(key);
    }

    @Override
    protected boolean isOn() {
        return ModConfig.getInstance().isTagSourceActive(this.source);
    }

    @Override
    protected void turnOn() {
        setEnabled(this.source, true);
    }

    @Override
    protected void turnOff() {
        setEnabled(this.source, false);
    }

    @Override
    protected String onText() {
        return sourceName() + " tags are on";
    }

    @Override
    protected String storedKey() {
        return ModConfig.getInstance().getTagSourceKey(this.source).trim();
    }

    @Override
    protected String readStoredKey(ModConfig cfg) {
        return cfg.getTagSourceKey(this.source);
    }

    @Override
    protected void storeKey(ModConfig cfg, String value) {
        cfg.setTagSourceKey(this.source, value);
        // What the source said under the old key is not what it says under this one
        BlacklistTags.forget(this.source);
    }

    @Override
    protected void addExtraButtons(int x, int y, int width) {
        if (this.source == TagSource.XADIA) {
            this.buttonList.add(new GuiButton(ID_XADIA_VERIFIED, x, y, width, 20,
                    verifiedLabel(ModConfig.getInstance().isXadiaVerifiedOnly())));
        }
    }

    @Override
    protected int extraHeight() {
        return this.source == TagSource.XADIA ? 24 : 0;
    }

    @Override
    protected String[] infoLines() {
        if (this.source == TagSource.XADIA) {
            return new String[]{
                    ChatColor.WHITE + "Hypixel player lookup with its own blacklist.",
                    ChatColor.GRAY + "Tags: hacker, risky, sniper, legit sniper,",
                    ChatColor.GRAY + "caution, alt",
                    ChatColor.GRAY + "Verified only asks Xadia to leave out",
                    ChatColor.GRAY + "tags it has not verified.",
                    ChatColor.YELLOW + "Key: " + ChatColor.GRAY + "join the Discord linked on xadia.club",
                    ChatColor.GRAY + "  and run /key generate with the Xadia bot"
            };
        }
        return new String[]{
                ChatColor.WHITE + "Community blacklist of Hypixel cheaters.",
                ChatColor.GRAY + "Tags: sniper, blatant, closet and confirmed",
                ChatColor.GRAY + "cheater, replays needed, and a few more",
                ChatColor.YELLOW + "Key: " + ChatColor.GRAY + "join the Discord linked on urchin.gg",
                ChatColor.GRAY + "  and add the Urchin bot - it gives you a key"
        };
    }

    @Override
    protected void extraAction(GuiButton button) {
        if (button.id != ID_XADIA_VERIFIED) {
            return;
        }

        ModConfig cfg = ModConfig.getInstance();
        boolean verifiedOnly = !cfg.isXadiaVerifiedOnly();
        cfg.setXadiaVerifiedOnly(verifiedOnly);
        cfg.save();
        // Xadia's answers were for the other setting
        BlacklistTags.forget(TagSource.XADIA);
        if (cfg.isTagSourceActive(TagSource.XADIA)) {
            triggerPlayerRefresh();
        }
        button.displayString = verifiedLabel(verifiedOnly);
    }

    private static String verifiedLabel(boolean verifiedOnly) {
        return "Tags: " + (verifiedOnly ? "verified only" : "all, verified or not");
    }

    /**
     * Turns a source on or off and saves. Players are loaded again when that changes what is asked:
     * whether a player has a TAG cell at all is settled when they are loaded.
     */
    static void setEnabled(TagSource source, boolean enabled) {
        PendingSwitches.cancel(source.getDisplayName());
        ModConfig cfg = ModConfig.getInstance();
        boolean wasActive = cfg.isTagSourceActive(source);
        cfg.setTagSourceEnabled(source, enabled);
        cfg.save();
        if (wasActive != cfg.isTagSourceActive(source)) {
            triggerPlayerRefresh();
        }
    }
}
