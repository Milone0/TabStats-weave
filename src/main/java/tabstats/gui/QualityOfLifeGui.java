package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.util.ChatColor;

/** Small helpers that belong to no gamemode in particular. */
public class QualityOfLifeGui extends GuiScreen {
    private static final int ID_DONE = 0;
    private static final int ID_MENTION = 1;

    /** How many settings there are, each a button plus the line under it that says what it does. */
    private static final int ROWS = 1;
    private static final int WIDTH = 200;
    private static final int ROW_HEIGHT = 20;
    private static final int ROW_STRIDE = 38;

    private final GuiScreen parent;
    private int top;

    public QualityOfLifeGui(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        super.initGui();
        this.buttonList.clear();

        this.top = Math.max(40, (this.height - ROWS * ROW_STRIDE - ROW_HEIGHT) / 2);
        int left = this.width / 2 - WIDTH / 2;
        this.buttonList.add(new GuiButton(ID_MENTION, left, this.top, WIDTH, ROW_HEIGHT, mentionLabel(ModConfig.getInstance())));
        this.buttonList.add(new GuiButton(ID_DONE, left, this.top + ROWS * ROW_STRIDE, WIDTH, ROW_HEIGHT, "Done"));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        ModConfig cfg = ModConfig.getInstance();
        switch (button.id) {
            case ID_MENTION:
                cfg.setMentionStatsEnabled(!cfg.isMentionStatsEnabled());
                button.displayString = mentionLabel(cfg);
                break;
            case ID_DONE:
                Minecraft.getMinecraft().displayGuiScreen(this.parent);
                return;
            default:
                return;
        }

        cfg.save();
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
        drawCenteredString(this.fontRendererObj, "Quality of Life", this.width / 2, this.top - 24, 0xFFFFFF);
        drawHint("Stats of whoever writes your name in a main lobby", this.top);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawHint(String text, int rowY) {
        drawCenteredString(this.fontRendererObj, ChatColor.GRAY + text, this.width / 2, rowY + ROW_HEIGHT + 3, 0xFFFFFF);
    }

    private static String mentionLabel(ModConfig cfg) {
        return "Name Mention: " + Labels.enabled(cfg.isMentionStatsEnabled());
    }
}
