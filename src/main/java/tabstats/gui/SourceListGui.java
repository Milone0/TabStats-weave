package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.playerapi.api.KeyCheck;
import tabstats.util.ChatColor;
import tabstats.util.Handler;

import java.util.HashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * A list of sources, one row each: a wide button with the source's name that opens its settings,
 * and a narrow one beside it that turns it on or off. A source that is on is written green. What
 * a source is like is said on its settings screen; under a row there is only room for a passing
 * note, such as how a key check went.
 */
abstract class SourceListGui extends GuiScreen {
    private static final int ID_DONE = 0;
    /** Row i opens its settings with SETTINGS_ID_BASE + i and is switched by TOGGLE_ID_BASE + i. */
    private static final int SETTINGS_ID_BASE = 100;
    private static final int TOGGLE_ID_BASE = 200;

    private static final int ROW_WIDTH = 220;
    private static final int TOGGLE_WIDTH = 56;
    private static final int GAP = 4;
    private static final int ROW_HEIGHT = 20;
    /** A button plus one line for a passing note under it. */
    private static final int ROW_STRIDE = ROW_HEIGHT + 14;

    private final GuiScreen parent;
    /**
     * A passing note per source, e.g. how a key check went; shown under its row. Kept beyond the
     * screen, as the answer may come once the list was left and opened again.
     */
    private static final Map<String, String> NOTES = new HashMap<>();
    private int titleY;
    private int listTop;

    protected SourceListGui(GuiScreen parent) {
        this.parent = parent;
    }

    protected abstract String title();

    protected abstract int rowCount();

    protected abstract String rowName(int row);

    protected abstract boolean isOn(int row);

    /** The narrow button's label, e.g. "On" or "Off". */
    protected abstract String toggleLabel(int row, boolean on);

    protected abstract void openSettings(int row);

    /** The narrow button was clicked. */
    protected abstract void toggle(int row);

    @Override
    public void initGui() {
        super.initGui();
        this.buttonList.clear();

        int rows = rowCount();
        int blockHeight = rows * ROW_STRIDE + 8 + ROW_HEIGHT;
        int top = Math.max(40, (this.height - blockHeight) / 2);
        this.titleY = top - 24;
        this.listTop = top;

        int x = this.width / 2 - ROW_WIDTH / 2;
        int nameWidth = ROW_WIDTH - TOGGLE_WIDTH - GAP;
        for (int row = 0; row < rows; row++) {
            boolean on = isOn(row);
            int y = rowY(row);
            String name = on ? ChatColor.GREEN + rowName(row) : rowName(row);
            this.buttonList.add(new GuiButton(SETTINGS_ID_BASE + row, x, y, nameWidth, ROW_HEIGHT, name));
            this.buttonList.add(new GuiButton(TOGGLE_ID_BASE + row, x + nameWidth + GAP, y, TOGGLE_WIDTH, ROW_HEIGHT,
                    PendingSwitches.isPending(rowName(row)) ? "Cancel" : toggleLabel(row, on)));
        }

        this.buttonList.add(new GuiButton(ID_DONE, x, this.listTop + rows * ROW_STRIDE + 8, ROW_WIDTH, ROW_HEIGHT, "Done"));
    }

    private int rowY(int row) {
        return this.listTop + row * ROW_STRIDE;
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        if (button.id == ID_DONE) {
            Minecraft.getMinecraft().displayGuiScreen(this.parent);
            return;
        }

        int settings = button.id - SETTINGS_ID_BASE;
        if (settings >= 0 && settings < rowCount()) {
            clearNote(rowName(settings));
            openSettings(settings);
            return;
        }

        int toggle = button.id - TOGGLE_ID_BASE;
        if (toggle >= 0 && toggle < rowCount()) {
            clearNote(rowName(toggle));
            if (PendingSwitches.isPending(rowName(toggle))) {
                // Clicked again while the key is being checked: leave the source off after all
                PendingSwitches.cancel(rowName(toggle));
            } else {
                toggle(toggle);
            }
            initGui();
        }
    }

    static void clearNote(String sourceName) {
        NOTES.remove(sourceName);
    }

    static void noteRejected(String sourceName) {
        NOTES.put(sourceName, ChatColor.RED + "Key rejected - click " + sourceName + " to change it");
    }

    static void noteUnreachable(String sourceName) {
        NOTES.put(sourceName, ChatColor.RED + "Could not reach " + sourceName + " - try again");
    }

    static String note(String sourceName) {
        return NOTES.get(sourceName);
    }

    /**
     * Turns a keyed source on, but only with a key it accepted: one checked this session goes on
     * right away, any other is checked first. Without a key the settings are opened instead -
     * {@code noKey} does that, with the settings set to turn the source on once its key works.
     * Turning the source off, or changing its key, before the answer is in cancels it.
     */
    protected void turnOnChecked(String sourceName, Supplier<String> storedKey, Function<String, KeyCheck> checker,
                                 Runnable turnOn, Runnable noKey) {
        String trimmed = trimmed(storedKey);
        if (trimmed.isEmpty()) {
            noKey.run();
            return;
        }

        if (VerifiedKeys.isAccepted(sourceName, trimmed)) {
            turnOn.run();
            return;
        }

        Object token = PendingSwitches.begin(sourceName);
        Handler.asExecutor(() -> {
            KeyCheck result = KeyCheck.of(checker, trimmed);
            Handler.onClientThread(() -> {
                if (!PendingSwitches.settle(sourceName, token)) {
                    return;
                }
                if (!trimmed.equals(trimmed(storedKey))) {
                    // The answer is about a key that is no longer in use
                    refreshOpenList();
                    return;
                }

                switch (result) {
                    case VALID:
                        VerifiedKeys.accept(sourceName, trimmed);
                        turnOn.run();
                        clearNote(sourceName);
                        break;
                    case INVALID:
                        VerifiedKeys.reject(sourceName);
                        noteRejected(sourceName);
                        break;
                    default:
                        noteUnreachable(sourceName);
                        break;
                }
                refreshOpenList();
            });
        });
    }

    private static String trimmed(Supplier<String> key) {
        String value = key.get();
        return value == null ? "" : value.trim();
    }

    /** Whichever list is open now - it may have been left and opened again during a check. */
    static void refreshOpenList() {
        GuiScreen open = Minecraft.getMinecraft().currentScreen;
        if (open instanceof SourceListGui) {
            open.initGui();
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
        drawCenteredString(this.fontRendererObj, title(), this.width / 2, this.titleY, 0xFFFFFF);

        for (int row = 0; row < rowCount(); row++) {
            String status = PendingSwitches.isPending(rowName(row))
                    ? ChatColor.GRAY + "Checking the key..." : note(rowName(row));
            if (status != null) {
                drawCenteredString(this.fontRendererObj, status, this.width / 2,
                        rowY(row) + ROW_HEIGHT + 3, 0xFFFFFF);
            }
        }

        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
