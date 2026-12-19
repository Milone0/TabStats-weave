package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.config.StatsSource;
import tabstats.util.ChatColor;

/**
 * Picks where stats come from. Every source is one button with a short note under it; the one in
 * use is drawn green and framed. Bordic is picked right here. Hypixel leads to its key screen,
 * since it can only be the source with a key Hypixel has accepted.
 */
public class StatsSourceGui extends GuiScreen {
    private static final int ID_DONE = 0;
    /** Source i has the button id SOURCE_ID_BASE + its ordinal. */
    private static final int SOURCE_ID_BASE = 100;

    private static final int ROW_WIDTH = 220;
    private static final int ROW_HEIGHT = 20;
    /** A button plus two lines of notes under it, plus some air. */
    private static final int ROW_STRIDE = ROW_HEIGHT + 30;
    private static final int FRAME_COLOR = 0xFF55FF55;

    private final GuiScreen parent;
    private int titleY;
    private int listTop;

    public StatsSourceGui(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        super.initGui();
        this.buttonList.clear();

        StatsSource[] sources = StatsSource.values();
        int blockHeight = sources.length * ROW_STRIDE + 8 + ROW_HEIGHT;
        int top = Math.max(40, (this.height - blockHeight) / 2);
        this.titleY = top - 24;
        this.listTop = top;

        StatsSource current = ModConfig.getInstance().getStatsSource();
        int x = this.width / 2 - ROW_WIDTH / 2;
        for (StatsSource source : sources) {
            this.buttonList.add(new GuiButton(SOURCE_ID_BASE + source.ordinal(), x, rowY(source), ROW_WIDTH, ROW_HEIGHT,
                    label(source, source == current)));
        }

        this.buttonList.add(new GuiButton(ID_DONE, x, this.listTop + sources.length * ROW_STRIDE + 8, ROW_WIDTH, ROW_HEIGHT, "Done"));
    }

    private int rowY(StatsSource source) {
        return this.listTop + source.ordinal() * ROW_STRIDE;
    }

    private static String label(StatsSource source, boolean selected) {
        return selected
                ? ChatColor.GREEN + "\u00bb " + source.getDisplayName() + " \u00ab"
                : source.getDisplayName();
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == ID_DONE) {
            Minecraft.getMinecraft().displayGuiScreen(this.parent);
            return;
        }

        int ordinal = button.id - SOURCE_ID_BASE;
        if (ordinal < 0 || ordinal >= StatsSource.values().length) {
            return;
        }

        switch (StatsSource.values()[ordinal]) {
            case BORDIC:
                ModConfig cfg = ModConfig.getInstance();
                boolean changed = cfg.getStatsSource() != StatsSource.BORDIC;
                cfg.setStatsSource(StatsSource.BORDIC);
                cfg.save();
                if (changed) {
                    AbstractApiKeyGui.triggerPlayerRefresh();
                }
                initGui();
                break;
            case HYPIXEL:
                // The key screen selects Hypixel once Hypixel has accepted the key
                Minecraft.getMinecraft().displayGuiScreen(new HypixelApiKeyGui(this));
                break;
            default:
                break;
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) {
            Minecraft.getMinecraft().displayGuiScreen(this.parent);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        drawCenteredString(this.fontRendererObj, "Stats Source", this.width / 2, this.titleY, 0xFFFFFF);

        StatsSource current = ModConfig.getInstance().getStatsSource();
        int x = this.width / 2 - ROW_WIDTH / 2;
        for (StatsSource source : StatsSource.values()) {
            int y = rowY(source);
            if (source == current) {
                drawFrame(x - 2, y - 2, x + ROW_WIDTH + 2, y + ROW_HEIGHT + 2);
            }

            String[] notes = notes(source, current);
            for (int i = 0; i < notes.length; i++) {
                drawCenteredString(this.fontRendererObj, notes[i], this.width / 2, y + ROW_HEIGHT + 4 + i * 10, 0xFFFFFF);
            }
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawFrame(int left, int top, int right, int bottom) {
        drawRect(left, top, right, top + 1, FRAME_COLOR);
        drawRect(left, bottom - 1, right, bottom, FRAME_COLOR);
        drawRect(left, top, left + 1, bottom, FRAME_COLOR);
        drawRect(right - 1, top, right, bottom, FRAME_COLOR);
    }

    /** Two short lines: what the source is like, and where it stands right now. */
    private static String[] notes(StatsSource source, StatsSource current) {
        switch (source) {
            case BORDIC:
                return new String[]{
                        ChatColor.GRAY + "No key needed, from the bordic.xyz cache",
                        ChatColor.DARK_GRAY + "Up to a day old, no winstreaks"
                };
            case HYPIXEL:
                String key = ModConfig.getInstance().getApiKey().trim();
                String state = current == StatsSource.HYPIXEL ? ChatColor.GREEN + "Key accepted, in use"
                        : key.isEmpty() ? ChatColor.DARK_GRAY + "No key yet - click to enter one"
                        : ChatColor.YELLOW + "Key saved, not in use - click to check it";
                return new String[]{
                        ChatColor.GRAY + "Live and complete, needs your own API key",
                        state
                };
            default:
                return new String[0];
        }
    }
}
