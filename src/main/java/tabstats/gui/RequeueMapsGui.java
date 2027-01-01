package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import net.minecraft.client.gui.GuiTextField;
import org.lwjgl.input.Keyboard;
import tabstats.config.ModConfig;
import tabstats.config.RequeueSettings;
import tabstats.util.BedwarsMaps;
import tabstats.util.ChatColor;
import tabstats.util.GameMaps;
import tabstats.util.Gamemodes;
import tabstats.util.HypixelLocation;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * The maps auto requeue leaves a pre-game lobby for: those with slow generators, all at once, and any picked from
 * the list. The field searches it, and buttons pick the gamemode and narrow it to the maps of one mode. A name that
 * is not on it, as of a new map, is offered to be added.
 */
public class RequeueMapsGui extends GuiScreen {
    private static final int ID_DONE = 0;
    private static final int ID_SLOW = 1;
    private static final int ID_CURRENT = 2;
    private static final int ID_BACK = 3;
    private static final int ID_NEXT = 4;
    private static final int ID_MODE = 5;
    private static final int ID_GAME = 6;
    /** Map i of the page is switched by MAP_ID_BASE + i. */
    private static final int MAP_ID_BASE = 100;

    private static final int COLUMNS = 3;
    private static final int MAX_ROWS = 10;
    private static final int COLUMN_WIDTH = 100;
    private static final int GAP = 4;
    private static final int WIDTH = COLUMNS * COLUMN_WIDTH + (COLUMNS - 1) * GAP;
    private static final int ROW_HEIGHT = 20;
    private static final int ROW_STRIDE = 21;
    private static final int LABEL_WIDTH = 44;
    /** The title, two rows of buttons, the search field and the hint. */
    private static final int HEAD_HEIGHT = 96;
    private static final int FOOT_HEIGHT = 4 + ROW_HEIGHT;
    private static final int MARGIN = 6;
    /** As long as the longest name on the list. */
    private static final int MAX_NAME = 16;

    private final GuiScreen parent;
    private GuiTextField search;
    /** The gamemode whose maps are listed: at first the one being played. */
    private String game;
    /** The only mode whose maps are listed; null for all. */
    private String mode;
    /** What the search found. It stays in this order while maps are switched, or they would move away from the mouse. */
    private List<String> found = new ArrayList<>();
    private int page;
    private int rows;
    private int left;
    private int top;
    /** Set by a click that changed what the buttons show. */
    private boolean rebuild;

    public RequeueMapsGui(GuiScreen parent) {
        this.parent = parent;
        this.game = Gamemodes.SKYWARS.equals(Gamemodes.resolveCurrent()) ? Gamemodes.SKYWARS : Gamemodes.BEDWARS;
    }

    private static RequeueSettings settings() {
        return ModConfig.getInstance().getRequeueSettings();
    }

    @Override
    public void initGui() {
        super.initGui();
        Keyboard.enableRepeatEvents(true);
        this.rows = Math.max(1, Math.min(MAX_ROWS, (this.height - 2 * MARGIN - HEAD_HEIGHT - FOOT_HEIGHT) / ROW_STRIDE));
        this.left = (this.width - WIDTH) / 2;
        this.top = Math.max(MARGIN, (this.height - HEAD_HEIGHT - this.rows * ROW_STRIDE - FOOT_HEIGHT) / 2);

        GuiTextField before = this.search;
        this.search = new GuiTextField(10, this.fontRendererObj, this.left + LABEL_WIDTH, this.top + 61, WIDTH - LABEL_WIDTH - 1, 18);
        this.search.setMaxStringLength(24);
        if (before == null) {
            this.search.setFocused(true);
            this.found = find("", this.game, this.mode);
        } else {
            TextFields.carryOver(before, this.search);
        }
        addButtons();
    }

    private void addButtons() {
        this.buttonList.clear();
        int half = (WIDTH - GAP) / 2;
        this.buttonList.add(new GuiButton(ID_GAME, this.left, this.top + 14, half, ROW_HEIGHT, "Game: " + Gamemodes.pretty(this.game)));
        this.buttonList.add(new GuiButton(ID_MODE, this.left + half + GAP, this.top + 14, half, ROW_HEIGHT,
                "Mode: " + (this.mode == null ? "All" : this.mode)));
        boolean bedwars = Gamemodes.BEDWARS.equals(this.game);
        GuiButton slow = new GuiButton(ID_SLOW, this.left, this.top + 36, half, ROW_HEIGHT, "Slow gen: " + (!bedwars ? "Bed Wars only"
                : settings().isSlowGenerators() ? ChatColor.RED + "Blacklisted" : ChatColor.GREEN + "Allowed"));
        slow.enabled = bedwars;
        this.buttonList.add(slow);
        String map = currentMap();
        boolean currentSlow = BedwarsMaps.isSlow(map, HypixelLocation.getMode());
        GuiButton current = new GuiButton(ID_CURRENT, this.left + half + GAP, this.top + 36, half, ROW_HEIGHT,
                map == null ? "This map: none" : "This map: " + coloured(Gamemodes.resolveCurrent(), map, map, currentSlow));
        current.enabled = map != null && !isLocked(currentSlow);
        this.buttonList.add(current);

        int pages = pages();
        this.page = Math.max(0, Math.min(this.page, pages - 1));
        int listTop = this.top + HEAD_HEIGHT;
        int first = this.page * perPage();
        for (int i = 0; i < perPage() && first + i < this.found.size(); i++) {
            String name = this.found.get(first + i);
            GuiButton button = new GuiButton(MAP_ID_BASE + i, this.left + i % COLUMNS * (COLUMN_WIDTH + GAP),
                    listTop + i / COLUMNS * ROW_STRIDE, COLUMN_WIDTH, ROW_HEIGHT, label(name));
            button.enabled = !isLocked(isSlow(name));
            this.buttonList.add(button);
        }

        int footY = listTop + this.rows * ROW_STRIDE + 4;
        GuiButton back = new GuiButton(ID_BACK, this.left, footY, 40, ROW_HEIGHT, "<");
        back.enabled = this.page > 0;
        this.buttonList.add(back);
        this.buttonList.add(new GuiButton(ID_DONE, this.left + 44, footY, WIDTH - 88, ROW_HEIGHT, "Done"));
        GuiButton next = new GuiButton(ID_NEXT, this.left + WIDTH - 40, footY, 40, ROW_HEIGHT, ">");
        next.enabled = this.page < pages - 1;
        this.buttonList.add(next);
    }

    /** The map being played, or null when there is none or no blacklist for its gamemode. */
    private static String currentMap() {
        return GameMaps.of(Gamemodes.resolveCurrent()) == null ? null : HypixelLocation.getMap();
    }

    private int perPage() {
        return this.rows * COLUMNS;
    }

    private int pages() {
        return Math.max(1, (this.found.size() + perPage() - 1) / perPage());
    }

    /**
     * The blacklisted maps first, then the others, each by name; ahead of them what was typed, if there is no such map.
     *
     * @param mode the only one whose maps to list; null for all
     */
    static List<String> find(String typed, String game, String mode) {
        GameMaps known = GameMaps.of(game);
        String wanted = GameMaps.key(typed);
        List<String> maps = new ArrayList<>();
        for (String map : settings().getMapBlacklist(game)) {
            if (GameMaps.key(map).contains(wanted) && (mode == null || known.isFor(map, mode))) {
                maps.add(map);
            }
        }
        for (String map : known.names()) {
            if (GameMaps.key(map).contains(wanted) && (mode == null || known.isFor(map, mode))
                    && !settings().isMapBlacklisted(game, map)) {
                maps.add(map);
            }
        }
        // Not one of another mode either: that is no new map
        if (!wanted.isEmpty() && !known.isKnown(typed) && !settings().isMapBlacklisted(game, typed)) {
            maps.add(0, typed.trim());
        }
        return maps;
    }

    /** All, then each mode, then all again. */
    private String nextMode() {
        List<String> modes = GameMaps.of(this.game).modes();
        int next = modes.indexOf(this.mode) + 1;
        return next < modes.size() ? modes.get(next) : null;
    }

    /** A map with slow generators keeps its golden star when it is blacklisted, be it by itself or with all of them. */
    private static String coloured(String game, String map, String name, boolean slow) {
        boolean blacklisted = settings().isMapBlacklisted(game, map) || isLocked(slow);
        return (slow ? ChatColor.GOLD + "* " + ChatColor.RESET : "") + (blacklisted ? ChatColor.RED.toString() : "") + name;
    }

    /** Whether a map is blacklisted with all slow ones: switching it by itself would change nothing. */
    private static boolean isLocked(boolean slow) {
        return slow && settings().isSlowGenerators();
    }

    private boolean isSlow(String map) {
        return Gamemodes.BEDWARS.equals(this.game) && (BedwarsMaps.isSlow(map) || BedwarsMaps.isSlowInSoloOnly(map));
    }

    private String label(String map) {
        boolean unknown = !settings().isMapBlacklisted(this.game, map) && !GameMaps.of(this.game).isKnown(map);
        // Only a name typed in can be too long for the button
        String name = map.length() > MAX_NAME ? map.substring(0, MAX_NAME - 3) + "..." : map;
        return unknown ? ChatColor.GREEN + "+ " + name : coloured(this.game, map, name, isSlow(map));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        switch (button.id) {
            case ID_DONE:
                Minecraft.getMinecraft().displayGuiScreen(this.parent);
                return;
            case ID_BACK:
                this.page--;
                this.rebuild = true;
                return;
            case ID_NEXT:
                this.page++;
                this.rebuild = true;
                return;
            case ID_MODE:
                this.mode = nextMode();
                listAgain();
                return;
            case ID_GAME:
                this.game = Gamemodes.BEDWARS.equals(this.game) ? Gamemodes.SKYWARS : Gamemodes.BEDWARS;
                this.mode = null;
                listAgain();
                return;
            case ID_SLOW:
                settings().setSlowGenerators(!settings().isSlowGenerators());
                break;
            case ID_CURRENT:
                toggle(Gamemodes.resolveCurrent(), currentMap());
                break;
            default:
                int index = this.page * perPage() + button.id - MAP_ID_BASE;
                if (button.id < MAP_ID_BASE || index >= this.found.size()) {
                    return;
                }
                toggle(this.game, this.found.get(index));
        }
        ModConfig.getInstance().save();
        this.rebuild = true;
    }

    /** For another gamemode or mode, once the click is over. */
    private void listAgain() {
        this.found = find(this.search.getText(), this.game, this.mode);
        this.page = 0;
        this.rebuild = true;
    }

    private static void toggle(String game, String map) {
        if (map != null) {
            settings().setMapBlacklisted(game, map, !settings().isMapBlacklisted(game, map));
        }
    }

    /** Rebuilt after the click, as in {@link StatColumnsGui}. */
    @Override
    protected void mouseClicked(int mouseX, int mouseY, int mouseButton) {
        super.mouseClicked(mouseX, mouseY, mouseButton);
        this.search.mouseClicked(mouseX, mouseY, mouseButton);
        rebuildIfNeeded();
    }

    void rebuildIfNeeded() {
        if (this.rebuild) {
            this.rebuild = false;
            addButtons();
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) {
            Minecraft.getMinecraft().displayGuiScreen(this.parent);
            return;
        }

        String before = this.search.getText();
        this.search.textboxKeyTyped(typedChar, keyCode);
        if (!before.equals(this.search.getText())) {
            search(this.search.getText());
        }
    }

    void search(String typed) {
        this.found = find(typed, this.game, this.mode);
        this.page = 0;
        addButtons();
    }

    @Override
    public void updateScreen() {
        this.search.updateCursorCounter();
    }

    @Override
    public void onGuiClosed() {
        Keyboard.enableRepeatEvents(false);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        int centerX = this.width / 2;
        drawCenteredString(this.fontRendererObj, "Auto Requeue: Maps", centerX, this.top, 0xFFFFFF);
        drawString(this.fontRendererObj, "Search", this.left, this.top + 66, 0xAAAAAA);
        this.search.drawTextBox();
        drawCenteredString(this.fontRendererObj, ChatColor.RED + "Red" + ChatColor.GRAY + " is blacklisted"
                + (Gamemodes.BEDWARS.equals(this.game) ? ", " + ChatColor.GOLD + "*" + ChatColor.GRAY + " has slow generators" : "")
                + " (" + (this.page + 1) + "/" + pages() + ")",
                centerX, this.top + 84, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }
}
