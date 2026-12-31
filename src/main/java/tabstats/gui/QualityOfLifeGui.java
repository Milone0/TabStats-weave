package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.util.ChatColor;

import java.util.Arrays;

/** Small helpers that belong to no gamemode in particular. */
public class QualityOfLifeGui extends GuiScreen {
    private static final int ID_DONE = 0;
    private static final int ID_MENTION = 1;
    private static final int ID_CLAIM = 2;
    private static final int ID_CLAIM_TOGGLE = 3;
    private static final int ID_COMPLETION = 4;
    private static final int ID_REQUEUE = 5;
    private static final int ID_REQUEUE_TOGGLE = 6;

    /** How many settings there are, each a button plus the line under it that says what it does. */
    private static final int ROWS = 4;
    private static final int WIDTH = 200;
    private static final int TOGGLE_WIDTH = 46;
    private static final int GAP = 4;
    private static final int ROW_HEIGHT = 20;
    private static final int ROW_STRIDE = 38;

    private final GuiScreen parent;
    private int top;
    private GuiButton claimButton;
    private GuiButton claimToggle;
    private GuiButton requeueButton;
    private GuiButton requeueToggle;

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

        // As in the lists of sources: the name opens the settings, the button beside it switches it
        int claimY = this.top + ROW_STRIDE;
        int nameWidth = WIDTH - TOGGLE_WIDTH - GAP;
        this.claimButton = new GuiButton(ID_CLAIM, left, claimY, nameWidth, ROW_HEIGHT, "");
        this.claimToggle = new GuiButton(ID_CLAIM_TOGGLE, left + nameWidth + GAP, claimY, TOGGLE_WIDTH, ROW_HEIGHT, "");
        this.buttonList.add(this.claimButton);
        this.buttonList.add(this.claimToggle);
        labelClaim(ModConfig.getInstance());
        this.buttonList.add(new GuiButton(ID_COMPLETION, left, this.top + 2 * ROW_STRIDE, WIDTH, ROW_HEIGHT, completionLabel(ModConfig.getInstance())));

        int requeueY = this.top + 3 * ROW_STRIDE;
        this.requeueButton = new GuiButton(ID_REQUEUE, left, requeueY, nameWidth, ROW_HEIGHT, "");
        this.requeueToggle = new GuiButton(ID_REQUEUE_TOGGLE, left + nameWidth + GAP, requeueY, TOGGLE_WIDTH, ROW_HEIGHT, "");
        this.buttonList.add(this.requeueButton);
        this.buttonList.add(this.requeueToggle);
        labelRequeue(ModConfig.getInstance());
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
            case ID_CLAIM:
                Minecraft.getMinecraft().displayGuiScreen(new AutoClaimGui(this));
                return;
            case ID_CLAIM_TOGGLE:
                cfg.setAutoClaimEnabled(!cfg.isAutoClaimEnabled());
                labelClaim(cfg);
                break;
            case ID_COMPLETION:
                cfg.setNameCompletionEnabled(!cfg.isNameCompletionEnabled());
                button.displayString = completionLabel(cfg);
                break;
            case ID_REQUEUE:
                Minecraft.getMinecraft().displayGuiScreen(new AutoRequeueGui(this));
                return;
            case ID_REQUEUE_TOGGLE:
                cfg.getRequeueSettings().setEnabled(!cfg.getRequeueSettings().isEnabled());
                labelRequeue(cfg);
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
        drawHint("Open the Delivery Man once to pick up all rewards", this.top + ROW_STRIDE);
        drawHint("Names in gray while you type, Tab fills them in", this.top + 2 * ROW_STRIDE);
        drawHint("Leaves pre-game lobbies for certain players or maps", this.top + 3 * ROW_STRIDE);
        super.drawScreen(mouseX, mouseY, partialTicks);
        // Drawn last, on top of everything
        if (!this.claimToggle.enabled && this.claimToggle.isMouseOver()) {
            drawHoveringText(Arrays.asList("Choose your rank first",
                    ChatColor.GRAY + "Click Auto Claim Reward to do so"), mouseX, mouseY);
        }
    }

    private void drawHint(String text, int rowY) {
        drawCenteredString(this.fontRendererObj, ChatColor.GRAY + text, this.width / 2, rowY + ROW_HEIGHT + 3, 0xFFFFFF);
    }

    private void labelClaim(ModConfig cfg) {
        boolean on = cfg.isAutoClaimEnabled();
        this.claimButton.displayString = (on ? ChatColor.GREEN.toString() : "") + "Auto Claim Reward";
        // Grayed out by the game, without the colour of its own that would hide it
        this.claimToggle.enabled = cfg.getRank() != null;
        this.claimToggle.displayString = this.claimToggle.enabled ? Labels.onOff(on) : "Off";
    }

    private void labelRequeue(ModConfig cfg) {
        boolean on = cfg.getRequeueSettings().isEnabled();
        this.requeueButton.displayString = (on ? ChatColor.GREEN.toString() : "") + "Auto Requeue";
        this.requeueToggle.displayString = Labels.onOff(on);
    }

    private static String mentionLabel(ModConfig cfg) {
        return "Name Mention: " + Labels.enabled(cfg.isMentionStatsEnabled());
    }

    private static String completionLabel(ModConfig cfg) {
        return "Name Completion: " + Labels.enabled(cfg.isNameCompletionEnabled());
    }
}
