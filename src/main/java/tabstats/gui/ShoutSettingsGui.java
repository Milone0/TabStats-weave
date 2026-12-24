package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import tabstats.config.ModConfig;
import tabstats.config.ShoutSettings;
import tabstats.config.StatColumnLayout;
import tabstats.util.ChatColor;
import tabstats.util.Gamemodes;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

/**
 * Settings for {@code /bw shout} and the same of the other gamemodes: whether it runs by itself at the start of a game, and the rules
 * that make a player "good" - a minimum per stat, an empty field meaning no rule for that stat. The
 * button after the last field goes through the gamemodes, which have rules of their own.
 * Everything is saved when the screen is left.
 */
public class ShoutSettingsGui extends GuiScreen {
    private static final int ID_AUTO = 1;
    private static final int ID_OWN_TEAM = 2;
    private static final int ID_MATCH = 3;
    private static final int ID_FLAGGED = 4;
    private static final int ID_DONE = 5;
    private static final int ID_AUTO_SOLO = 6;
    private static final int ID_AUTO_WHO = 7;
    private static final int ID_AUTO_TAGS = 8;
    private static final int ID_GAMEMODE = 9;

    private static final int WIDTH = 220;
    private static final int ROW_HEIGHT = 20;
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

    private final GuiScreen parent;
    private final List<GuiTextField> fields = new ArrayList<>();
    private final List<int[]> labelPositions = new ArrayList<>();
    private GuiButton soloButton;
    private GuiButton whoButton;
    private GuiButton tagsButton;
    private GuiButton ownTeamButton;
    private GuiButton matchButton;
    private GuiButton flaggedButton;
    private GuiButton gamemodeButton;
    private GuiButton doneButton;
    /** Whose rules are shown. */
    private String gamemode = Gamemodes.BEDWARS;
    /** Where Done goes below the rules, and where without them. */
    private int doneY;
    private int doneYWithoutRules;
    private int titleY;
    private int hintY;

    public ShoutSettingsGui(GuiScreen parent) {
        this.parent = parent;
    }

    private static ShoutSettings settings() {
        return ModConfig.getInstance().getShoutSettings();
    }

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

        boolean tight = MIN_TOP + blockHeight(ROW_STRIDE, RULE_STRIDE) > this.height;
        int rowStride = tight ? TIGHT_STRIDE : ROW_STRIDE;
        int ruleStride = tight ? TIGHT_RULE_STRIDE : RULE_STRIDE;
        int top = Math.max(tight ? TIGHT_MIN_TOP : MIN_TOP, (this.height - blockHeight(rowStride, ruleStride)) / 2);
        int left = this.width / 2 - WIDTH / 2;

        this.titleY = top - 18;
        ShoutSettings settings = settings();
        int halfWidth = (WIDTH - ROW_GAP) / 2;
        this.buttonList.add(new GuiButton(ID_AUTO, left, top, halfWidth, ROW_HEIGHT, autoLabel(settings)));
        this.soloButton = new GuiButton(ID_AUTO_SOLO, left + halfWidth + ROW_GAP, top, halfWidth, ROW_HEIGHT, soloLabel(settings));
        this.buttonList.add(this.soloButton);
        int right = left + halfWidth + ROW_GAP;
        this.whoButton = new GuiButton(ID_AUTO_WHO, left, top + rowStride, halfWidth, ROW_HEIGHT, whoLabel(settings));
        this.buttonList.add(this.whoButton);
        this.tagsButton = new GuiButton(ID_AUTO_TAGS, right, top + rowStride, halfWidth, ROW_HEIGHT, "Which tags...");
        this.buttonList.add(this.tagsButton);
        this.ownTeamButton = new GuiButton(ID_OWN_TEAM, left, top + rowStride * 2, halfWidth, ROW_HEIGHT, ownTeamLabel(settings));
        this.buttonList.add(this.ownTeamButton);
        this.matchButton = new GuiButton(ID_MATCH, right, top + rowStride * 2, halfWidth, ROW_HEIGHT, matchLabel(settings));
        this.buttonList.add(this.matchButton);
        this.flaggedButton = new GuiButton(ID_FLAGGED, left, top + rowStride * 3, WIDTH, ROW_HEIGHT, flaggedLabel(settings));
        this.buttonList.add(this.flaggedButton);

        this.hintY = top + rowStride * 4 + 2;
        int rulesTop = this.hintY + 12;
        int columnWidth = (WIDTH - RULE_GAP) / RULE_COLUMNS;
        String[] stats = ShoutSettings.ruleStats(this.gamemode);
        for (int i = 0; i < stats.length; i++) {
            int x = left + (i % RULE_COLUMNS) * (columnWidth + RULE_GAP);
            int y = rulesTop + (i / RULE_COLUMNS) * ruleStride;

            GuiTextField field = new GuiTextField(100 + i, this.fontRendererObj, x + LABEL_WIDTH, y,
                    columnWidth - LABEL_WIDTH, ROW_HEIGHT - 2);
            field.setMaxStringLength(8);
            if (before.isEmpty()) {
                field.setText(format(settings.getMinimum(this.gamemode, stats[i])));
            } else {
                TextFields.carryOver(before.get(i), field);
            }
            this.fields.add(field);
            this.labelPositions.add(new int[]{x, y + 5});
        }

        this.gamemodeButton = new GuiButton(ID_GAMEMODE, left + columnWidth + RULE_GAP,
                rulesTop + (RULE_ROWS - 1) * ruleStride - 1, columnWidth, ROW_HEIGHT,
                "For: " + ChatColor.YELLOW + Gamemodes.pretty(this.gamemode));
        this.buttonList.add(this.gamemodeButton);

        this.doneY = rulesTop + RULE_ROWS * ruleStride + 8;
        this.doneYWithoutRules = top + rowStride * 3 + 8;
        this.doneButton = new GuiButton(ID_DONE, left, this.doneY, WIDTH, ROW_HEIGHT, "Done");
        this.buttonList.add(this.doneButton);
        showWhatMatters(settings);
    }

    /** From the first row to the Done button, both included. */
    private static int blockHeight(int rowStride, int ruleStride) {
        return 4 * rowStride + 14 + RULE_ROWS * ruleStride + 8 + ROW_HEIGHT;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        ShoutSettings settings = settings();
        switch (button.id) {
            case ID_AUTO:
                settings.setAutoShout(!settings.isAutoShout());
                button.displayString = autoLabel(settings);
                showWhatMatters(settings);
                break;
            case ID_AUTO_SOLO:
                settings.setAutoShoutInSolo(!settings.isAutoShoutInSolo());
                button.displayString = soloLabel(settings);
                break;
            case ID_AUTO_WHO:
                settings.setAutoTaggedOnly(!settings.isAutoTaggedOnly());
                button.displayString = whoLabel(settings);
                showWhatMatters(settings);
                break;
            case ID_AUTO_TAGS:
                Minecraft.getMinecraft().displayGuiScreen(new ShoutTagsGui(this));
                return;
            case ID_OWN_TEAM:
                settings.setIncludeOwnTeam(!settings.isIncludeOwnTeam());
                button.displayString = ownTeamLabel(settings);
                break;
            case ID_MATCH:
                settings.setMatchAll(!settings.isMatchAll());
                button.displayString = matchLabel(settings);
                break;
            case ID_FLAGGED:
                settings.setAlwaysShowFlagged(!settings.isAlwaysShowFlagged());
                button.displayString = flaggedLabel(settings);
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
                return;
        }

        ModConfig.getInstance().save();
    }

    /** Whether the settings for good players are hidden: an auto shout about tagged players has no use for them. */
    private static boolean rulesHidden() {
        return settings().isAutoShout() && settings().isAutoTaggedOnly();
    }

    /**
     * What only matters to auto shout can only be changed while that is on, and what makes a good
     * player is not shown while only tagged ones are reported. The top rows stay where they are,
     * so the button just clicked does not move away from the mouse.
     */
    private void showWhatMatters(ShoutSettings settings) {
        this.soloButton.enabled = settings.isAutoShout();
        this.whoButton.enabled = settings.isAutoShout();
        this.tagsButton.enabled = settings.isAutoShout() && settings.isAutoTaggedOnly();

        boolean hidden = rulesHidden();
        this.matchButton.visible = !hidden;
        this.flaggedButton.visible = !hidden;
        this.gamemodeButton.visible = !hidden;
        this.ownTeamButton.setWidth(hidden ? WIDTH : (WIDTH - ROW_GAP) / 2);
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

        super.keyTyped(typedChar, keyCode);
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
        drawCenteredString(this.fontRendererObj, "Shout Settings", this.width / 2, this.titleY, 0xFFFFFF);
        if (!rulesHidden()) {
            drawRules();
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawRules() {
        drawCenteredString(this.fontRendererObj, ChatColor.GRAY + "A good " + Gamemodes.pretty(this.gamemode)
                        + " player reaches at least (empty = no rule):",
                this.width / 2, this.hintY, 0xFFFFFF);

        String[] stats = ShoutSettings.ruleStats(this.gamemode);
        for (int i = 0; i < this.fields.size(); i++) {
            int[] position = this.labelPositions.get(i);
            drawString(this.fontRendererObj, stats[i], position[0], position[1], 0xAAAAAA);
            this.fields.get(i).drawTextBox();
        }
    }

    /** Takes over the minimums typed in; a field that does not read as a number keeps the old rule. */
    private void storeMinimums() {
        ShoutSettings settings = settings();
        String[] stats = ShoutSettings.ruleStats(this.gamemode);
        for (int i = 0; i < this.fields.size(); i++) {
            String text = this.fields.get(i).getText().trim();
            String stat = stats[i];
            if (text.isEmpty()) {
                settings.setMinimum(this.gamemode, stat, null);
                continue;
            }

            try {
                settings.setMinimum(this.gamemode, stat, Double.parseDouble(text));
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

    private static String whoLabel(ShoutSettings settings) {
        return "Auto: " + ChatColor.YELLOW + (settings.isAutoTaggedOnly() ? "Tagged only" : "Good players");
    }

    private static String format(Double value) {
        if (value == null) {
            return "";
        }
        return value == Math.floor(value) ? Long.toString(value.longValue()) : Double.toString(value);
    }

    private static String autoLabel(ShoutSettings settings) {
        return "Auto shout: " + Labels.onOff(settings.isAutoShout());
    }

    private static String soloLabel(ShoutSettings settings) {
        return "In Solo: " + Labels.onOff(settings.isAutoShoutInSolo());
    }

    private static String ownTeamLabel(ShoutSettings settings) {
        return "Own team: " + (settings.isIncludeOwnTeam() ? ChatColor.GREEN + "Included" : ChatColor.RED + "Left out");
    }

    private static String matchLabel(ShoutSettings settings) {
        return "Good: " + ChatColor.YELLOW + (settings.isMatchAll() ? "every rule" : "any rule");
    }

    private static String flaggedLabel(ShoutSettings settings) {
        return "Nicks & blacklist tags: " + (settings.isAlwaysShowFlagged()
                ? ChatColor.GREEN + "Always shown" : ChatColor.YELLOW + "Rules apply");
    }
}
