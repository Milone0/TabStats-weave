package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.util.ChatColor;

/** Bordic has nothing to set up; its screen says what to expect of it. */
public class BordicInfoGui extends GuiScreen {
    private static final String[] LINES = {
            ChatColor.WHITE + "Stats from the bordic.xyz cache of Hypixel data.",
            "",
            ChatColor.GREEN + "+ " + ChatColor.GRAY + "No key, nothing to set up",
            ChatColor.RED + "- " + ChatColor.GRAY + "Hours old, up to about a day",
            ChatColor.RED + "- " + ChatColor.GRAY + "No winstreaks, no Duels stats per mode",
            ChatColor.RED + "- " + ChatColor.GRAY + "Players bordic.xyz never cached show no stats",
            ChatColor.RED + "- " + ChatColor.GRAY + "Can pause for a while if bordic.xyz blocks requests",
    };

    private final GuiScreen parent;
    private int top;

    public BordicInfoGui(GuiScreen parent) {
        this.parent = parent;
    }

    @Override
    public void initGui() {
        super.initGui();
        this.buttonList.clear();
        int blockHeight = 24 + LINES.length * 12 + 12 + 20;
        this.top = Math.max(20, (this.height - blockHeight) / 2);
        this.buttonList.add(new GuiButton(0, this.width / 2 - 110, this.top + 24 + LINES.length * 12 + 12, 220, 20, "Back"));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == 0) {
            Minecraft.getMinecraft().displayGuiScreen(this.parent);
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
        drawCenteredString(this.fontRendererObj, "Bordic", this.width / 2, this.top, 0xFFFFFF);
        int left = this.width / 2 - 110;
        for (int i = 0; i < LINES.length; i++) {
            drawString(this.fontRendererObj, LINES[i], left, this.top + 24 + i * 12, 0xFFFFFF);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
