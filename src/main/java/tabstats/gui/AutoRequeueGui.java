package tabstats.gui;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;
import tabstats.config.ModConfig;
import tabstats.config.RequeueSettings;
import tabstats.util.ChatColor;

/** Settings for auto requeue: whether it is on, and the ways to what a pre-game lobby is left for. */
public class AutoRequeueGui extends GuiScreen {
    private static final int ID_DONE = 0;
    private static final int ID_AUTO = 1;
    private static final int ID_PLAYERS = 2;
    private static final int ID_PLAYERS_TOGGLE = 3;
    private static final int ID_MAPS = 4;
    private static final int ID_MAPS_TOGGLE = 5;

    private static final int ROWS = 3;
    private static final int WIDTH = 200;
    private static final int TOGGLE_WIDTH = 46;
    private static final int GAP = 4;
    private static final int ROW_HEIGHT = 20;
    private static final int ROW_STRIDE = 38;

    private final GuiScreen parent;
    private int top;
    private GuiButton auto;
    private GuiButton players;
    private GuiButton maps;

    public AutoRequeueGui(GuiScreen parent) {
        this.parent = parent;
    }

    private static RequeueSettings settings() {
        return ModConfig.getInstance().getRequeueSettings();
    }

    @Override
    public void initGui() {
        super.initGui();
        this.buttonList.clear();

        this.top = Math.max(40, (this.height - ROWS * ROW_STRIDE - ROW_HEIGHT) / 2);
        int left = this.width / 2 - WIDTH / 2;
        this.auto = new GuiButton(ID_AUTO, left, this.top, WIDTH, ROW_HEIGHT, "");
        this.buttonList.add(this.auto);
        // As in the lists of sources: the name opens the settings, the button beside it switches it
        this.players = addRow(ID_PLAYERS, ID_PLAYERS_TOGGLE, left, 1, "Players");
        this.maps = addRow(ID_MAPS, ID_MAPS_TOGGLE, left, 2, "Maps");
        showStates();
        this.buttonList.add(new GuiButton(ID_DONE, left, this.top + ROWS * ROW_STRIDE, WIDTH, ROW_HEIGHT, "Done"));
    }

    /** @return the button that switches it */
    private GuiButton addRow(int id, int toggleId, int left, int row, String name) {
        int y = this.top + row * ROW_STRIDE;
        int nameWidth = WIDTH - TOGGLE_WIDTH - GAP;
        this.buttonList.add(new GuiButton(id, left, y, nameWidth, ROW_HEIGHT, name + "..."));
        GuiButton toggle = new GuiButton(toggleId, left + nameWidth + GAP, y, TOGGLE_WIDTH, ROW_HEIGHT, "");
        this.buttonList.add(toggle);
        return toggle;
    }

    /** All three, as switching one can switch the others. */
    private void showStates() {
        RequeueSettings settings = settings();
        this.auto.displayString = "Auto Requeue: " + Labels.enabled(settings.isEnabled());
        this.players.displayString = Labels.onOff(settings.isPlayers());
        this.maps.displayString = Labels.onOff(settings.isMaps());
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        RequeueSettings settings = settings();
        switch (button.id) {
            case ID_AUTO:
                settings.setEnabled(!settings.isEnabled());
                break;
            case ID_PLAYERS:
                Minecraft.getMinecraft().displayGuiScreen(new RequeuePlayersGui(this));
                return;
            case ID_PLAYERS_TOGGLE:
                settings.setPlayers(!settings.isPlayers());
                break;
            case ID_MAPS:
                Minecraft.getMinecraft().displayGuiScreen(new RequeueMapsGui(this));
                return;
            case ID_MAPS_TOGGLE:
                settings.setMaps(!settings.isMaps());
                break;
            case ID_DONE:
                Minecraft.getMinecraft().displayGuiScreen(this.parent);
                return;
            default:
                return;
        }

        showStates();
        ModConfig.getInstance().save();
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) {
            Minecraft.getMinecraft().displayGuiScreen(this.parent);
        }
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        drawCenteredString(this.fontRendererObj, "Auto Requeue", this.width / 2, this.top - 24, 0xFFFFFF);
        drawHint("Leaves a pre-game lobby, never a game", 0);
        drawHint("Good or tagged players who write in the chat", 1);
        drawHint("Your map blacklist, and slow generators", 2);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private void drawHint(String text, int row) {
        drawCenteredString(this.fontRendererObj, ChatColor.GRAY + text, this.width / 2, this.top + row * ROW_STRIDE + ROW_HEIGHT + 3, 0xFFFFFF);
    }
}
