package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.config.ShoutSettings;
import tabstats.config.TagKind;
import tabstats.playerapi.api.BlacklistTags;
import tabstats.util.ChatColor;

/** Which blacklist tags auto shout reports while it is set to tagged players only. */
public class ShoutTagsGui extends GuiScreen {
    private static final int ID_DONE = 0;
    /** Tag i is switched by TAG_ID_BASE + i. */
    private static final int TAG_ID_BASE = 100;

    private static final int WIDTH = 304;
    private static final int GAP = 4;
    private static final int ROW_HEIGHT = 20;
    private static final int ROW_STRIDE = 24;

    private final GuiScreen parent;
    private int top;

    public ShoutTagsGui(GuiScreen parent) {
        this.parent = parent;
    }

    private static ShoutSettings settings() {
        return ModConfig.getInstance().getShoutSettings();
    }

    @Override
    public void initGui() {
        super.initGui();
        this.buttonList.clear();

        TagKind[] kinds = TagKind.values();
        int rows = (kinds.length + 1) / 2;
        this.top = Math.max(48, (this.height - rows * ROW_STRIDE - 8 - ROW_HEIGHT) / 2);
        int left = this.width / 2 - WIDTH / 2;
        int columnWidth = (WIDTH - GAP) / 2;
        for (int i = 0; i < kinds.length; i++) {
            this.buttonList.add(new GuiButton(TAG_ID_BASE + i, left + (i % 2) * (columnWidth + GAP),
                    this.top + (i / 2) * ROW_STRIDE, columnWidth, ROW_HEIGHT, label(kinds[i])));
        }
        this.buttonList.add(new GuiButton(ID_DONE, left, this.top + rows * ROW_STRIDE + 8, WIDTH, ROW_HEIGHT, "Done"));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == ID_DONE) {
            Minecraft.getMinecraft().displayGuiScreen(this.parent);
            return;
        }

        int index = button.id - TAG_ID_BASE;
        if (index >= 0 && index < TagKind.values().length) {
            TagKind kind = TagKind.values()[index];
            settings().setAutoTag(kind, !settings().isAutoTag(kind));
            ModConfig.getInstance().save();
            button.displayString = label(kind);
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
        drawCenteredString(this.fontRendererObj, "Auto Shout Tags", this.width / 2, this.top - 34, 0xFFFFFF);
        String hint = BlacklistTags.anyActive()
                ? ChatColor.GRAY + "Players with one of these tags are reported:"
                : ChatColor.RED + "No blacklist is on - turn one on under Blacklists";
        drawCenteredString(this.fontRendererObj, hint, this.width / 2, this.top - 16, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private static String label(TagKind kind) {
        return kind.getDisplayName() + ": " + (settings().isAutoTag(kind) ? ChatColor.GREEN + "On" : ChatColor.RED + "Off");
    }
}
