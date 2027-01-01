package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import tabstats.config.ModConfig;
import tabstats.config.PlayerRules;
import tabstats.config.StatColumnLayout;
import tabstats.util.ChatColor;
import tabstats.util.Gamemodes;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * A screen for {@link PlayerRules}: rows of buttons, which are up to the subclass, and below them a minimum
 * per stat, an empty field meaning no rule for that stat. The button after the last field goes through the
 * gamemodes, which have rules of their own. Everything is saved when the screen is left.
 */
abstract class RulesGui extends GuiScreen {
    /* Not to be used by a subclass. */
    private static final int ID_MATCH = 3;
    private static final int ID_FLAGGED = 4;
    private static final int ID_DONE = 5;
    private static final int ID_GAMEMODE = 9;

    private static final int WIDTH = 220;
    static final int ROW_HEIGHT = 20;
    private static final int ROW_STRIDE = 24;
    /** The same where the screen is too low for that. */
    private static final int TIGHT_STRIDE = 21;
    private static final int ROW_GAP = 4;
    private static final int LABEL_WIDTH = 46;
    private static final int RULE_GAP = 10;
    private static final int RULE_STRIDE = 22;
    private static final int TIGHT_RULE_STRIDE = 20;
    private static final int RULE_COLUMNS = 2;
    /** Enough for Bed Wars, which has the most rules, and the gamemode button in the last place. */
    private static final int RULE_ROWS = 4;
    /** Room for the title above the first row. */
    private static final int MIN_TOP = 30;
    private static final int TIGHT_MIN_TOP = 24;

    /** Minecraft's own for a text field. */
    private static final int TEXT_COLOR = 0xE0E0E0;
    private static final int LACKING_COLOR = 0x555555;

    private final GuiScreen parent;
    private final String title;
    /** How many rows of buttons there are. The last one is about the rules alone. */
    private final int rows;
    private final List<GuiTextField> fields = new ArrayList<>();
    /** What each field said when it was filled or stored last: only one that says something else was typed in. */
    private final List<String> stored = new ArrayList<>();
    private final List<int[]> labelPositions = new ArrayList<>();
    private GuiButton matchButton;
    private GuiButton flaggedButton;
    private GuiButton gamemodeButton;
    private GuiButton doneButton;
    /** Whose rules are shown. */
    private String gamemode = Gamemodes.BEDWARS;
    private int left;
    private int top;
    private int rowStride;
    /** Where Done goes below the rules, and where without them. */
    private int doneY;
    private int doneYWithoutRules;
    private int hintY;

    RulesGui(GuiScreen parent, String title, int rows) {
        this.parent = parent;
        this.title = title;
        this.rows = rows;
    }

    abstract PlayerRules rules();

    /** Adds the buttons above the rules. */
    abstract void addButtons();

    /** @return whether the button was one of the subclass that changed a setting */
    abstract boolean press(GuiButton button);

    /** Whether what makes a good player does not matter, and so is hidden. */
    abstract boolean rulesHidden();

    /** The line above the minimums. */
    abstract String hint(String gamemode);

    /** What happens to nicks and tagged players whatever the rules say. */
    abstract String alwaysLabel();

    @Override
    public void initGui() {
        super.initGui();
        // So that a key held down types, or deletes, more than once
        Keyboard.enableRepeatEvents(true);
        this.buttonList.clear();
        // Not empty when only the window changed its size: what was typed is not stored yet
        List<GuiTextField> before = new ArrayList<>(this.fields);
        this.fields.clear();
        this.labelPositions.clear();
        if (before.isEmpty()) {
            this.stored.clear();
        }

        boolean tight = MIN_TOP + blockHeight(ROW_STRIDE, RULE_STRIDE) > this.height;
        this.rowStride = tight ? TIGHT_STRIDE : ROW_STRIDE;
        int ruleStride = tight ? TIGHT_RULE_STRIDE : RULE_STRIDE;
        this.top = Math.max(tight ? TIGHT_MIN_TOP : MIN_TOP, (this.height - blockHeight(this.rowStride, ruleStride)) / 2);
        this.left = this.width / 2 - WIDTH / 2;
        addButtons();

        this.hintY = rowY(this.rows) + 2;
        int rulesTop = this.hintY + 12;
        int columnWidth = (WIDTH - RULE_GAP) / RULE_COLUMNS;
        String[] stats = PlayerRules.ruleStats(this.gamemode);
        for (int i = 0; i < stats.length; i++) {
            int x = this.left + (i % RULE_COLUMNS) * (columnWidth + RULE_GAP);
            int y = rulesTop + (i / RULE_COLUMNS) * ruleStride;

            GuiTextField field = new GuiTextField(100 + i, this.fontRendererObj, x + LABEL_WIDTH, y,
                    columnWidth - LABEL_WIDTH, ROW_HEIGHT - 2);
            field.setMaxStringLength(8);
            if (before.isEmpty()) {
                field.setText(format(rules().getMinimum(this.gamemode, stats[i])));
                this.stored.add(field.getText());
            } else {
                TextFields.carryOver(before.get(i), field);
            }
            this.fields.add(field);
            this.labelPositions.add(new int[]{x, y + 5});
        }

        this.gamemodeButton = new GuiButton(ID_GAMEMODE, this.left + columnWidth + RULE_GAP,
                rulesTop + (RULE_ROWS - 1) * ruleStride - 1, columnWidth, ROW_HEIGHT,
                "For: " + ChatColor.YELLOW + Gamemodes.pretty(this.gamemode));
        this.buttonList.add(this.gamemodeButton);

        this.doneY = rulesTop + RULE_ROWS * ruleStride + 8;
        this.doneYWithoutRules = rowY(this.rows - 1) + 8;
        this.doneButton = new GuiButton(ID_DONE, this.left, this.doneY, WIDTH, ROW_HEIGHT, "Done");
        this.buttonList.add(this.doneButton);
        showWhatMatters();
    }

    /** From the first row to the Done button, both included. */
    private int blockHeight(int rowStride, int ruleStride) {
        return this.rows * rowStride + 14 + RULE_ROWS * ruleStride + 8 + ROW_HEIGHT;
    }

    private int rowY(int row) {
        return this.top + row * this.rowStride;
    }

    final GuiButton addLeft(int id, int row, String label) {
        return add(new GuiButton(id, this.left, rowY(row), halfWidth(), ROW_HEIGHT, label));
    }

    final GuiButton addRight(int id, int row, String label) {
        return add(new GuiButton(id, this.left + halfWidth() + ROW_GAP, rowY(row), halfWidth(), ROW_HEIGHT, label));
    }

    /** The button for whether one rule is enough, on the right. */
    final void addMatch(int row) {
        this.matchButton = addRight(ID_MATCH, row, matchLabel());
    }

    /** The button for nicks and tags, in the last row. */
    final void addFlagged() {
        this.flaggedButton = add(new GuiButton(ID_FLAGGED, this.left, rowY(this.rows - 1), WIDTH, ROW_HEIGHT, flaggedLabel()));
    }

    private GuiButton add(GuiButton button) {
        this.buttonList.add(button);
        return button;
    }

    private static int halfWidth() {
        return (WIDTH - ROW_GAP) / 2;
    }

    /** Makes a button on the left as wide as the screen's block, as the one beside it is hidden, or puts it back. */
    static void fillRow(GuiButton button, boolean fill) {
        button.setWidth(fill ? WIDTH : halfWidth());
    }

    @Override
    protected final void actionPerformed(GuiButton button) {
        PlayerRules rules = rules();
        switch (button.id) {
            case ID_MATCH:
                rules.setMatchAll(!rules.isMatchAll());
                button.displayString = matchLabel();
                break;
            case ID_FLAGGED:
                rules.setAlwaysShowFlagged(!rules.isAlwaysShowFlagged());
                button.displayString = flaggedLabel();
                break;
            case ID_GAMEMODE:
                storeMinimums();
                List<String> gamemodes = Arrays.asList(StatColumnLayout.GAMEMODES);
                this.gamemode = gamemodes.get((gamemodes.indexOf(this.gamemode) + 1) % gamemodes.size());
                this.fields.clear();
                initGui();
                return;
            case ID_DONE:
                close();
                return;
            default:
                if (!press(button)) {
                    return;
                }
                showWhatMatters();
        }

        ModConfig.getInstance().save();
    }

    /**
     * The rules are hidden while they do not matter. The button for that always works, as it is the way back
     * to them. The top rows stay where they are, so the button just clicked does not move away from the mouse.
     */
    void showWhatMatters() {
        boolean hidden = rulesHidden();
        this.matchButton.visible = !hidden;
        this.flaggedButton.visible = !hidden;
        this.gamemodeButton.visible = !hidden;
        this.doneButton.yPosition = hidden ? this.doneYWithoutRules : this.doneY;
        if (hidden) {
            // Keeps what was typed, but takes no more keys
            for (GuiTextField field : this.fields) {
                field.setFocused(false);
            }
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) {
            close();
            return;
        }

        for (GuiTextField field : this.fields) {
            if (field.isFocused() && field.textboxKeyTyped(typedChar, keyCode)) {
                /* Only a number makes sense here, so anything else is dropped as it is typed. */
                TextFields.keepNumber(field);
                return;
            }
        }
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        if (rulesHidden()) {
            return;
        }

        for (GuiTextField field : this.fields) {
            field.mouseClicked(mouseX, mouseY, mouseButton);
        }
    }

    @Override
    public void updateScreen() {
        for (GuiTextField field : this.fields) {
            field.updateCursorCounter();
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        drawCenteredString(this.fontRendererObj, this.title, this.width / 2, this.top - 18, 0xFFFFFF);
        if (!rulesHidden()) {
            drawRules();
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
        String lacking = lackingAt(mouseX, mouseY);
        if (lacking != null) {
            drawHoveringText(Arrays.asList(lacking + " does not work with Bordic",
                    ChatColor.GRAY + "Needs the Hypixel API as stats source"), mouseX, mouseY);
        }
    }

    /** The stat under the mouse if the source in use has nothing for it, or null. */
    final String lackingAt(int mouseX, int mouseY) {
        if (rulesHidden()) {
            return null;
        }
        String[] stats = PlayerRules.ruleStats(this.gamemode);
        for (int i = 0; i < this.fields.size(); i++) {
            GuiTextField field = this.fields.get(i);
            if (mouseX >= this.labelPositions.get(i)[0] && mouseX < field.xPosition + field.getWidth()
                    && mouseY >= field.yPosition && mouseY < field.yPosition + ROW_HEIGHT - 2) {
                return rules().isLacking(stats[i]) ? stats[i] : null;
            }
        }
        return null;
    }

    private void drawRules() {
        drawCenteredString(this.fontRendererObj, ChatColor.GRAY + hint(this.gamemode), this.width / 2, this.hintY, 0xFFFFFF);

        String[] stats = PlayerRules.ruleStats(this.gamemode);
        for (int i = 0; i < this.fields.size(); i++) {
            int[] position = this.labelPositions.get(i);
            boolean lacking = rules().isLacking(stats[i]);
            drawString(this.fontRendererObj, stats[i], position[0], position[1], lacking ? LACKING_COLOR : 0xAAAAAA);
            // Still to be typed in, for when Hypixel is the source
            this.fields.get(i).setTextColor(lacking ? LACKING_COLOR : TEXT_COLOR);
            this.fields.get(i).drawTextBox();
        }
    }

    /**
     * Takes over the minimums typed in; a field that does not read as a number keeps the old rule. So does one
     * left alone: it may have been too short for the value, or the config was read only after it was filled.
     */
    private void storeMinimums() {
        PlayerRules rules = rules();
        String[] stats = PlayerRules.ruleStats(this.gamemode);
        for (int i = 0; i < this.fields.size(); i++) {
            String text = this.fields.get(i).getText();
            if (text.equals(this.stored.get(i))) {
                continue;
            }

            try {
                rules.setMinimum(this.gamemode, stats[i], text.trim().isEmpty() ? null : Double.valueOf(text));
                this.stored.set(i, text);
            } catch (NumberFormatException ignored) {
                // "1.2.3" and the like - the rule stays as it was
            }
        }

        ModConfig.getInstance().save();
    }

    /** Also when the server closes the screen, for a new world say: what was typed counts all the same. */
    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
        storeMinimums();
    }

    private void close() {
        Minecraft.getMinecraft().displayGuiScreen(this.parent);
    }

    private static String format(Double value) {
        if (value == null) {
            return "";
        }
        return value == Math.floor(value) ? Long.toString(value.longValue()) : BigDecimal.valueOf(value).stripTrailingZeros().toPlainString();
    }

    private String matchLabel() {
        return "Good: " + ChatColor.YELLOW + (rules().isMatchAll() ? "every rule" : "any rule");
    }

    private String flaggedLabel() {
        return "Nicks & blacklist tags: " + (rules().isAlwaysShowFlagged()
                ? ChatColor.GREEN + alwaysLabel() : ChatColor.YELLOW + "Rules apply");
    }

    static String whoLabel(boolean taggedOnly) {
        return "Auto: " + ChatColor.YELLOW + (taggedOnly ? "Tagged only" : "Good players");
    }
}
