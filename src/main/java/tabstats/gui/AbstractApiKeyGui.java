package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import org.lwjgl.input.Keyboard;
import tabstats.TabStats;
import tabstats.config.ModConfig;


abstract class AbstractApiKeyGui extends GuiScreen {
    /** Well above any key in use: the field cuts off the rest without a word, and Save would store that. */
    private static final int MAX_KEY_LENGTH = 256;
    private static final int SHOW_WIDTH = 60;
    private static final int SHOW_GAP = 10;

    private final GuiScreen parent;
    private MaskedGuiTextField apiField;
    private boolean showingApiKey;
    private int fieldX;
    private int fieldY;
    private int fieldWidth;
    private int titleY;
    private int buttonRowY;

    protected AbstractApiKeyGui(GuiScreen parent) {
        this.parent = parent;
    }

    protected abstract String getScreenTitle();

    protected abstract String readStoredKey(ModConfig cfg);

    protected abstract void storeKey(ModConfig cfg, String value);

    /** Whether the source the key belongs to is in use. */
    protected abstract boolean isOn();

    /** The label of the save button. */
    protected String saveLabel() {
        return "Save";
    }

    /** A line under the buttons, e.g. what became of the last save; null for none. */
    protected String statusLine() {
        return null;
    }

    /**
     * Called after Save with the key now stored, whether or not it changed - a screen that checks
     * keys checks it again either way.
     */
    protected void afterSave(String key) {
    }

    /** Called after Clear emptied the field. The stored key is still there until Save. */
    protected void afterClear() {
    }

    /** Adds the screen's own settings below the status line, starting at {@code y}. */
    protected void addExtraButtons(int x, int y, int width) {
    }

    /** How much room {@link #addExtraButtons} takes, so the info lines go below it. */
    protected int extraHeight() {
        return 0;
    }

    /** What the source is like, drawn at the bottom of the screen; none by default. */
    protected String[] infoLines() {
        return new String[0];
    }

    /** Handles a button added by {@link #addExtraButtons}; ids from 10 up are free. */
    protected void extraAction(GuiButton button) {
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void initGui() {
        super.initGui();
        // So that a key held down types, or deletes, more than once
        Keyboard.enableRepeatEvents(true);
        this.buttonList.clear();

        // Room for the info lines below: the whole block is centred
        int blockHeight = 110 + extraHeight() + (infoLines().length == 0 ? 0 : 8 + infoLines().length * 11);
        this.titleY = Math.max(10, (this.height - blockHeight) / 2);
        this.fieldWidth = Math.max(220, this.fontRendererObj.getStringWidth("WWWWWWWW-WWWW-WWWW-WWWW-WWWWWWWWWWWW") + 10);
        this.fieldX = fieldX(this.width, this.fieldWidth);
        this.fieldY = this.titleY + 32;

        // There already when only the window changed its size: what was typed is not saved yet
        MaskedGuiTextField before = this.apiField;
        this.apiField = new MaskedGuiTextField(3, this.fontRendererObj, this.fieldX, this.fieldY, this.fieldWidth, 20);
        this.apiField.setMaxStringLength(MAX_KEY_LENGTH);
        if (before == null) {
            this.apiField.setText(getInitialValue());
            this.apiField.setFocused(true);
        } else {
            TextFields.carryOver(before, this.apiField);
        }
        this.apiField.setRevealing(this.showingApiKey);

        this.buttonList.add(new GuiButton(4, this.fieldX + this.fieldWidth + SHOW_GAP, this.fieldY, SHOW_WIDTH, 20, visibilityLabel()));

        int buttonSpacing = 4;
        int actionButtonWidth = (this.fieldWidth - buttonSpacing * 2) / 3;
        this.buttonRowY = this.fieldY + 32;

        this.buttonList.add(new GuiButton(0, this.fieldX, this.buttonRowY, actionButtonWidth, 20, saveLabel()));
        this.buttonList.add(new GuiButton(1, this.fieldX + actionButtonWidth + buttonSpacing, this.buttonRowY, actionButtonWidth, 20, "Clear"));
        this.buttonList.add(new GuiButton(2, this.fieldX + (actionButtonWidth + buttonSpacing) * 2, this.buttonRowY, actionButtonWidth, 20, "Back"));

        addExtraButtons(this.fieldX, this.buttonRowY + 46, this.fieldWidth);
    }

    /** Centred, unless that leaves no room for the Show button beside the field. */
    static int fieldX(int screenWidth, int fieldWidth) {
        return Math.min(screenWidth / 2 - fieldWidth / 2, screenWidth - 4 - SHOW_WIDTH - SHOW_GAP - fieldWidth);
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case 0:
                handleSave();
                break;
            case 1:
                handleClear();
                break;
            case 2:
                returnToParent();
                break;
            case 4:
                toggleVisibility(button);
                break;
            default:
                extraAction(button);
                break;
        }
    }

    private void handleSave() {
        ModConfig cfg = ModConfig.getInstance();
        String newKey = normalize(this.apiField.getText());
        String currentKey = normalize(readStoredKey(cfg));

        boolean changed = !newKey.equals(currentKey);
        if (changed) {
            boolean wasOn = isOn();
            storeKey(cfg, newKey);
            cfg.save();
            this.apiField.setText(newKey);
            this.apiField.setRevealing(this.showingApiKey);
            refreshIfInUse(wasOn);
        }

        afterSave(newKey);
    }

    /** Only empties the field: leaving without Save keeps the key, and Save with an empty field removes it. */
    private void handleClear() {
        this.apiField.setText("");
        this.apiField.setFocused(true);
        afterClear();
    }

    /** The key of a source that is off changes nothing on screen; turning it on later refreshes by itself. */
    private void refreshIfInUse(boolean wasOn) {
        if (wasOn || isOn()) {
            triggerPlayerRefresh();
        }
    }

    private void toggleVisibility(GuiButton button) {
        this.showingApiKey = !this.showingApiKey;
        button.displayString = visibilityLabel();
        this.apiField.setRevealing(this.showingApiKey);
    }

    private String visibilityLabel() {
        return this.showingApiKey ? "Hide" : "Show";
    }

    /**
     * Loads every player's stats again, e.g. because they now come from somewhere else. Also while
     * the mod is off: the old stats are dropped then, and load anew once it is back on.
     */
    protected static void triggerPlayerRefresh() {
        TabStats instance = TabStats.getTabStats();
        if (instance == null || instance.getStatWorld() == null) {
            return;
        }

        try {
            instance.getStatWorld().recheckAllPlayers();
        } catch (Exception ignored) {
            // Silent fail - don't spam console
        }
    }

    private void returnToParent() {
        Minecraft.getMinecraft().displayGuiScreen(this.parent);
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) {
            returnToParent();
            return;
        }

        if (this.apiField.textboxKeyTyped(typedChar, keyCode)) {
            return;
        }

        super.keyTyped(typedChar, keyCode);
    }

    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        // The field first: a click beside it takes the focus away, which Clear then gives back
        this.apiField.mouseClicked(mouseX, mouseY, mouseButton);
        super.mouseClicked(mouseX, mouseY, mouseButton);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        drawCenteredString(this.fontRendererObj, getScreenTitle(), this.width / 2, this.titleY, 0xFFFFFF);
        drawString(this.fontRendererObj, getScreenTitle() + " Key:", this.fieldX, this.fieldY - 12, 0xAAAAAA);
        this.apiField.drawTextBox();
        super.drawScreen(mouseX, mouseY, partialTicks);

        String status = statusLine();
        if (status != null) {
            drawCenteredString(this.fontRendererObj, status, this.width / 2, this.buttonRowY + 30, 0xFFFFFF);
        }

        // Left-aligned lines, the block as a whole centred
        String[] info = infoLines();
        int infoWidth = 0;
        for (String line : info) {
            infoWidth = Math.max(infoWidth, this.fontRendererObj.getStringWidth(line));
        }
        int infoX = this.width / 2 - infoWidth / 2;
        int infoY = this.buttonRowY + 46 + extraHeight() + 8;
        for (int i = 0; i < info.length; i++) {
            drawString(this.fontRendererObj, info[i], infoX, infoY + i * 11, 0xFFFFFF);
        }
    }

    private String getInitialValue() {
        ModConfig cfg = ModConfig.getInstance();
        String stored = readStoredKey(cfg);
        return stored == null ? "" : stored;
    }

    private String normalize(String value) {
        return value == null ? "" : value.trim();
    }
}
