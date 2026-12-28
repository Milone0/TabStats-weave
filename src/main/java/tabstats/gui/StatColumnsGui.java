package tabstats.gui;

import tabstats.config.ModConfig;
import tabstats.config.StatColumnLayout;
import tabstats.util.ChatColor;
import tabstats.util.Gamemodes;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

import java.util.Arrays;
import java.util.List;
import java.util.Locale;

/**
 * Picks which stat columns the tab shows and in what order, laid out like the vanilla server list:
 * the entry at the top is the column drawn first, and each row carries its own move buttons.
 *
 * <p>The columns differ per gamemode, so the screen edits one gamemode at a time and starts on
 * whichever one the player is currently in.
 */
public class StatColumnsGui extends GuiScreen {
    private static final int ID_GAMEMODE = 1;
    private static final int ID_RESET = 2;
    private static final int ID_DONE = 3;
    private static final int ID_SORT = 4;
    /** Row i owns the three ids starting here: toggle, move up, move down. */
    private static final int ROW_ID_BASE = 100;
    private static final int ROW_ID_STRIDE = 3;

    private static final int ROW_WIDTH = 220;
    /** As narrow as a row gets with its full label. In two halves on a narrow screen the labels are shortened. */
    private static final int FULL_LABEL_WIDTH = 207;
    private static final int ROW_HEIGHT = 20;
    private static final int ROW_GAP = 2;
    private static final int ARROW_WIDTH = 20;
    /** Room between the gamemode button and the first row, where the ordering hint sits. */
    private static final int HINT_GAP = 16;
    /** Space between the two halves of the list when it is too long for one. */
    private static final int COLUMN_GAP = 4;
    /** Kept free at either side of the screen. */
    private static final int SIDE_MARGIN = 2;

    private final GuiScreen parent;
    private int gamemodeIndex;
    private int titleY;
    private int listTop;
    private boolean shortLabels;
    /** Set by a click that changed what the buttons show. */
    private boolean rebuild;

    public StatColumnsGui(GuiScreen parent) {
        this.parent = parent;
        this.gamemodeIndex = indexOfCurrentGamemode();
    }

    private static int indexOfCurrentGamemode() {
        String current = Gamemodes.resolveCurrent();
        if (current == null) {
            return 0;
        }

        for (int i = 0; i < StatColumnLayout.GAMEMODES.length; i++) {
            if (StatColumnLayout.GAMEMODES[i].equals(current)) {
                return i;
            }
        }

        return 0;
    }

    private String gamemode() {
        return StatColumnLayout.GAMEMODES[this.gamemodeIndex];
    }

    private StatColumnLayout layout() {
        return ModConfig.getInstance().getStatColumns();
    }

    @Override
    public void initGui() {
        super.initGui();
        this.buttonList.clear();

        List<StatColumnLayout.Column> columns = layout().getColumns(gamemode());

        int centerX = this.width / 2;
        int rowStride = ROW_HEIGHT + ROW_GAP;

        /*
         * One list while it fits on screen; otherwise it continues in a second column to the right,
         * so the buttons at the bottom stay reachable on small windows. The gamemode and sort
         * buttons then share a line as well, and the rows get as narrow as they have to.
         */
        int listColumns = 1;
        int rowsPerColumn = columns.size();
        int rowWidth = ROW_WIDTH;
        int blockHeight = blockHeight(rowsPerColumn, rowStride, 2);
        int halfScreen = (this.width - 2 * SIDE_MARGIN - COLUMN_GAP) / 2;
        if (32 + blockHeight > this.height) {
            listColumns = 2;
            rowsPerColumn = (columns.size() + 1) / 2;
            rowWidth = Math.min(ROW_WIDTH, halfScreen);
            blockHeight = blockHeight(rowsPerColumn, rowStride, 1);
        }
        this.shortLabels = rowWidth < FULL_LABEL_WIDTH;
        int listWidth = listColumns * rowWidth + (listColumns - 1) * COLUMN_GAP;
        int listX = centerX - listWidth / 2;
        int top = Math.max(32, (this.height - blockHeight) / 2);

        this.titleY = top - 22;
        int gamemodeY = top;
        int sortX = listColumns == 2 ? listX + rowWidth + COLUMN_GAP : listX;
        int sortY = listColumns == 2 ? gamemodeY : gamemodeY + rowStride;
        this.listTop = sortY + ROW_HEIGHT + HINT_GAP;

        this.buttonList.add(new GuiButton(ID_GAMEMODE, listX, gamemodeY, rowWidth, ROW_HEIGHT,
                "Gamemode: " + prettyGamemode(gamemode())));
        this.buttonList.add(new GuiButton(ID_SORT, sortX, sortY, rowWidth, ROW_HEIGHT,
                sortLabel(layout().getSortKey(gamemode()))));

        int toggleWidth = rowWidth - (ARROW_WIDTH + ROW_GAP) * 2;
        int shownSoFar = 0;

        for (int i = 0; i < columns.size(); i++) {
            StatColumnLayout.Column column = columns.get(i);
            int rowX = listX + (i / rowsPerColumn) * (rowWidth + COLUMN_GAP);
            int rowY = this.listTop + (i % rowsPerColumn) * rowStride;
            int baseId = ROW_ID_BASE + i * ROW_ID_STRIDE;

            if (column.isEnabled() && !isLacking(column)) {
                shownSoFar++;
            }

            GuiButton toggle = new GuiButton(baseId, rowX, rowY, toggleWidth, ROW_HEIGHT,
                    formatRowLabel(column, shownSoFar));
            // Grayed out by the game. It can still be moved
            toggle.enabled = !isLacking(column);
            this.buttonList.add(toggle);

            GuiButton up = new GuiButton(baseId + 1, rowX + toggleWidth + ROW_GAP, rowY, ARROW_WIDTH, ROW_HEIGHT, "^");
            up.enabled = i > 0;
            this.buttonList.add(up);

            GuiButton down = new GuiButton(baseId + 2, rowX + toggleWidth + ARROW_WIDTH + ROW_GAP * 2, rowY,
                    ARROW_WIDTH, ROW_HEIGHT, "v");
            down.enabled = i < columns.size() - 1;
            this.buttonList.add(down);
        }

        int bottomY = this.listTop + rowsPerColumn * rowStride + 8;
        int rowX = centerX - ROW_WIDTH / 2;
        int halfWidth = (ROW_WIDTH - ROW_GAP * 2) / 2;
        this.buttonList.add(new GuiButton(ID_RESET, rowX, bottomY, halfWidth, ROW_HEIGHT, "Reset"));
        this.buttonList.add(new GuiButton(ID_DONE, rowX + halfWidth + ROW_GAP * 2, bottomY, halfWidth, ROW_HEIGHT, "Done"));
    }

    /** Gamemode and sort buttons on one line or two, hint, the rows and the Reset/Done line. */
    private static int blockHeight(int rows, int rowStride, int topLines) {
        return topLines * rowStride - ROW_GAP + HINT_GAP + rows * rowStride + 8 + ROW_HEIGHT;
    }

    /** What the sort button says: by name, or the column each team is sorted by. */
    private String sortLabel(String sortKey) {
        if (this.shortLabels) {
            return "Sort: " + (sortKey == null ? "by name" : ChatColor.YELLOW + sortKey);
        }
        return sortKey == null
                ? "Sort teams: by name"
                : "Sort teams: " + ChatColor.YELLOW + sortKey + ChatColor.RESET + ", highest first";
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == ID_DONE) {
            Minecraft.getMinecraft().displayGuiScreen(this.parent);
            return;
        }

        if (button.id == ID_GAMEMODE) {
            this.gamemodeIndex = (this.gamemodeIndex + 1) % StatColumnLayout.GAMEMODES.length;
            this.rebuild = true;
            return;
        }

        if (button.id == ID_SORT) {
            layout().cycleSort(gamemode());
            ModConfig.getInstance().save();
            this.rebuild = true;
            return;
        }

        if (button.id == ID_RESET) {
            layout().resetToDefaults(gamemode());
            ModConfig.getInstance().save();
            this.rebuild = true;
            return;
        }

        if (button.id < ROW_ID_BASE) {
            return;
        }

        int offset = button.id - ROW_ID_BASE;
        int index = offset / ROW_ID_STRIDE;
        int action = offset % ROW_ID_STRIDE;

        boolean changed;
        switch (action) {
            case 0:
                changed = layout().toggle(gamemode(), index);
                break;
            case 1:
                changed = layout().moveUp(gamemode(), index);
                break;
            default:
                changed = layout().moveDown(gamemode(), index);
                break;
        }

        if (changed) {
            ModConfig.getInstance().save();
            this.rebuild = true;
        }
    }

    /**
     * The game walks the button list while it handles a click. Rebuilt in the middle of that, a
     * button that moved under the mouse would be pressed by the same click - so it is done after.
     */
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
        drawCenteredString(this.fontRendererObj, "Stat Columns", this.width / 2, this.titleY, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
        drawCenteredString(this.fontRendererObj, ChatColor.GRAY + "Top of the list is drawn first",
                this.width / 2, this.listTop - 12, 0xFFFFFF);
        drawLackingHint(mouseX, mouseY);
    }

    /** Says why a column is grayed out while the mouse is on it. Drawn last, on top of everything. */
    private void drawLackingHint(int mouseX, int mouseY) {
        List<StatColumnLayout.Column> columns = layout().getColumns(gamemode());
        for (GuiButton button : this.buttonList) {
            int offset = button.id - ROW_ID_BASE;
            if (offset < 0 || offset % ROW_ID_STRIDE != 0 || !button.isMouseOver()) {
                continue;
            }

            StatColumnLayout.Column column = columns.get(offset / ROW_ID_STRIDE);
            if (isLacking(column)) {
                drawHoveringText(Arrays.asList(column.getKey() + " does not work with Bordic",
                        ChatColor.GRAY + "Needs the Hypixel API as stats source"), mouseX, mouseY);
            }
            return;
        }
    }

    /**
     * @param position the column's place among the shown ones, so the numbering matches what the
     *                 tab actually draws rather than the raw list index
     */
    private String formatRowLabel(StatColumnLayout.Column column, int position) {
        String name = column.getName().trim();
        if (this.shortLabels) {
            // The name has to do
            name = column.getKey();
        } else if (StatColumnLayout.PING.equals(column.getKey())) {
            // Says where the requests go before anyone switches it on
            name = name + " (bordic.xyz)";
        } else if (StatColumnLayout.SEEN.equals(column.getKey())) {
            name = name + " (games together)";
        } else if (StatColumnLayout.isLive(name)) {
            // Read from the game itself, not from the API
            name = name + " (live)";
        }

        if (isLacking(column)) {
            // No colour, so that it is gray like any button that is off
            return name;
        }

        if (column.isEnabled()) {
            return ChatColor.GREEN + (position + ". " + name);
        }

        return ChatColor.DARK_GRAY + (name + " (hidden)");
    }

    private static boolean isLacking(StatColumnLayout.Column column) {
        return ModConfig.getInstance().getStatsSource().lacks(column.getKey());
    }

    private String prettyGamemode(String gamemode) {
        if (gamemode == null || gamemode.isEmpty()) {
            return "";
        }

        return gamemode.charAt(0) + gamemode.substring(1).toLowerCase(Locale.ROOT);
    }
}
