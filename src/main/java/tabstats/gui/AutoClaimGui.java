package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.HypixelRank;
import tabstats.config.ModConfig;
import tabstats.config.RewardKind;
import tabstats.config.RewardRanking;
import tabstats.util.ChatColor;

import java.util.List;

/**
 * The player's rank, without which auto claim cannot be switched on, and the ranking of what a daily
 * reward can hold: of the three cards, the one that is highest in this list is picked.
 */
public class AutoClaimGui extends GuiScreen {
    private static final int ID_RESET = 1;
    private static final int ID_DONE = 2;
    /** One for each {@link HypixelRank}. */
    private static final int RANK_ID_BASE = 10;
    /** Row i owns the two ids starting here: move up, move down. */
    private static final int ROW_ID_BASE = 100;
    private static final int ROW_ID_STRIDE = 2;

    private static final int ROW_WIDTH = 180;
    private static final int ROW_HEIGHT = 20;
    private static final int ROW_STRIDE = ROW_HEIGHT + 2;
    private static final int ARROW_WIDTH = 20;
    private static final int GAP = 2;
    /** Between the two halves of the list when it is too long for one, and beside them. */
    private static final int COLUMN_GAP = 8;
    private static final int RANK_WIDTH = 50;
    private static final int RANKS_Y = 26;
    /** The title, the line above the ranks, the ranks and the line above the list. */
    private static final int HEAD_HEIGHT = 62;

    private final GuiScreen parent;
    private int titleY;
    private int listX;
    private int listTop;
    private int rowsPerColumn;
    private int rowWidth;
    /** Set by a click that changed what the buttons show. */
    private boolean rebuild;

    public AutoClaimGui(GuiScreen parent) {
        this.parent = parent;
    }

    private static RewardRanking ranking() {
        return ModConfig.getInstance().getRewardRanking();
    }

    @Override
    public void initGui() {
        super.initGui();
        this.buttonList.clear();

        int rows = ranking().getOrder().size();
        int columns = height(rows) + 8 > this.height ? 2 : 1;
        this.rowsPerColumn = (rows + columns - 1) / columns;
        this.rowWidth = Math.min(ROW_WIDTH, (this.width - 3 * COLUMN_GAP) / 2);
        this.listX = (this.width - columns * this.rowWidth - (columns - 1) * COLUMN_GAP) / 2;
        this.titleY = Math.max(4, (this.height - height(this.rowsPerColumn)) / 2);
        this.listTop = this.titleY + HEAD_HEIGHT;

        HypixelRank[] ranks = HypixelRank.values();
        int ranksX = (this.width - ranks.length * (RANK_WIDTH + GAP) + GAP) / 2;
        for (HypixelRank rank : ranks) {
            boolean chosen = rank == ModConfig.getInstance().getRank();
            this.buttonList.add(new GuiButton(RANK_ID_BASE + rank.ordinal(), ranksX + rank.ordinal() * (RANK_WIDTH + GAP),
                    this.titleY + RANKS_Y, RANK_WIDTH, ROW_HEIGHT, (chosen ? ChatColor.GREEN.toString() : "") + rank.getLabel()));
        }

        for (int i = 0; i < rows; i++) {
            int down = rowX(i) + this.rowWidth - ARROW_WIDTH;
            addArrow(ROW_ID_BASE + i * ROW_ID_STRIDE, down - GAP - ARROW_WIDTH, rowY(i), "^", i > 0);
            addArrow(ROW_ID_BASE + i * ROW_ID_STRIDE + 1, down, rowY(i), "v", i < rows - 1);
        }

        int bottomY = this.listTop + this.rowsPerColumn * ROW_STRIDE + 4;
        int half = (ROW_WIDTH - 4) / 2;
        int left = (this.width - ROW_WIDTH) / 2;
        this.buttonList.add(new GuiButton(ID_RESET, left, bottomY, half, ROW_HEIGHT, "Reset"));
        this.buttonList.add(new GuiButton(ID_DONE, left + half + 4, bottomY, half, ROW_HEIGHT, "Done"));
    }

    private static int height(int rows) {
        return HEAD_HEIGHT + rows * ROW_STRIDE + 4 + ROW_HEIGHT;
    }

    private int rowX(int row) {
        return this.listX + row / this.rowsPerColumn * (this.rowWidth + COLUMN_GAP);
    }

    private int rowY(int row) {
        return this.listTop + row % this.rowsPerColumn * ROW_STRIDE;
    }

    private void addArrow(int id, int x, int y, String label, boolean enabled) {
        GuiButton arrow = new GuiButton(id, x, y, ARROW_WIDTH, ROW_HEIGHT, label);
        arrow.enabled = enabled;
        this.buttonList.add(arrow);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == ID_DONE) {
            Minecraft.getMinecraft().displayGuiScreen(this.parent);
            return;
        }

        if (button.id == ID_RESET) {
            ranking().resetToDefaults();
        } else if (button.id >= ROW_ID_BASE) {
            int row = (button.id - ROW_ID_BASE) / ROW_ID_STRIDE;
            boolean up = (button.id - ROW_ID_BASE) % ROW_ID_STRIDE == 0;
            if (!(up ? ranking().moveUp(row) : ranking().moveDown(row))) {
                return;
            }
        } else if (button.id >= RANK_ID_BASE && button.id < RANK_ID_BASE + HypixelRank.values().length) {
            ModConfig.getInstance().setRank(HypixelRank.values()[button.id - RANK_ID_BASE]);
        } else {
            return;
        }
        ModConfig.getInstance().save();
        this.rebuild = true;
    }

    /** Rebuilt after the click, as in {@link StatColumnsGui}. */
    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        rebuildIfNeeded();
    }

    void rebuildIfNeeded() {
        if (this.rebuild) {
            this.rebuild = false;
            initGui();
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
        int centerX = this.width / 2;
        drawCenteredString(this.fontRendererObj, "Auto Claim Reward", centerX, this.titleY, 0xFFFFFF);
        drawCenteredString(this.fontRendererObj, ModConfig.getInstance().getRank() == null
                ? ChatColor.YELLOW + "Choose your rank to be able to switch it on" : ChatColor.GRAY + "Your rank",
                centerX, this.titleY + 15, 0xFFFFFF);
        drawCenteredString(this.fontRendererObj, ChatColor.GRAY + "Picks the card that is highest in this list",
                centerX, this.titleY + 50, 0xFFFFFF);

        List<RewardKind> order = ranking().getOrder();
        for (int i = 0; i < order.size(); i++) {
            drawString(this.fontRendererObj, ChatColor.GRAY + (i + 1 + ". ") + ChatColor.WHITE + order.get(i).getLabel(),
                    rowX(i) + 2, rowY(i) + 6, 0xFFFFFF);
        }
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
