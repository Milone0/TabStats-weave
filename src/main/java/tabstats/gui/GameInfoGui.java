package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.util.ChatColor;

/** What the player is told about while a Bed Wars game is running. Only they see any of it. */
public class GameInfoGui extends GuiScreen {
    private static final int ID_DONE = 0;
    private static final int ID_BED = 1;
    private static final int ID_OBSIDIAN = 2;

    private static final int WIDTH = 200;
    private static final int ROW_HEIGHT = 20;
    /** A button plus the line under it that says what it does. */
    private static final int ROW_STRIDE = 38;

    private final GuiScreen parent;
    private int top;

    public GameInfoGui(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        super.initGui();
        this.buttonList.clear();

        ModConfig cfg = ModConfig.getInstance();
        this.top = Math.max(40, (this.height - 2 * ROW_STRIDE - ROW_HEIGHT) / 2);
        int left = this.width / 2 - WIDTH / 2;
        this.buttonList.add(new GuiButton(ID_BED, left, this.top, WIDTH, ROW_HEIGHT, bedLabel(cfg)));
        this.buttonList.add(new GuiButton(ID_OBSIDIAN, left, this.top + ROW_STRIDE, WIDTH, ROW_HEIGHT, obsidianLabel(cfg)));
        this.buttonList.add(new GuiButton(ID_DONE, left, this.top + 2 * ROW_STRIDE, WIDTH, ROW_HEIGHT, "Done"));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        ModConfig cfg = ModConfig.getInstance();
        switch (button.id) {
            case ID_BED:
                cfg.setBedAlertEnabled(!cfg.isBedAlertEnabled());
                button.displayString = bedLabel(cfg);
                break;
            case ID_OBSIDIAN:
                cfg.setObsidianAlertEnabled(!cfg.isObsidianAlertEnabled());
                button.displayString = obsidianLabel(cfg);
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
        drawCenteredString(this.fontRendererObj, "Game Info", this.width / 2, this.top - 24, 0xFFFFFF);
        drawHint("Sound and chat line when an enemy nears your bed", this.top);
        drawHint("Chat line when another team places obsidian", this.top + ROW_STRIDE);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawHint(String text, int rowY) {
        drawCenteredString(this.fontRendererObj, ChatColor.GRAY + text, this.width / 2, rowY + ROW_HEIGHT + 3, 0xFFFFFF);
    }

    private static String bedLabel(ModConfig cfg) {
        return "Bed Alert: " + onOff(cfg.isBedAlertEnabled());
    }

    private static String obsidianLabel(ModConfig cfg) {
        return "Obsidian Alert: " + onOff(cfg.isObsidianAlertEnabled());
    }

    private static String onOff(boolean enabled) {
        return enabled ? ChatColor.GREEN + "Enabled" : ChatColor.RED + "Disabled";
    }
}
