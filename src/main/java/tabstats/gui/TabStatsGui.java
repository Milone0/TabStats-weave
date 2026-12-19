package tabstats.gui;

import tabstats.TabStats;
import tabstats.config.ModConfig;
import tabstats.listener.GameOverlayListener;
import tabstats.render.StatsTab;
import tabstats.util.ChatColor;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiButton;
import net.minecraft.client.gui.GuiScreen;

public class TabStatsGui extends GuiScreen {
    private GuiButton headerFooterButton;
    private GuiButton modToggleButton;
    private GuiButton bedAlertButton;
    private int titleY;

    @Override
    public void initGui() {
        super.initGui();
        this.buttonList.clear();
        this.titleY = this.height / 2 - 94;
        int buttonHeight = 20;
        int rowSpacing = 24;
        int singleButtonWidth = 200;
        int centerX = this.width / 2;
        int toggleX = centerX - singleButtonWidth / 2;
        int modToggleY = this.titleY + rowSpacing;
        int statColumnsY = modToggleY + rowSpacing;
        int shoutY = statColumnsY + rowSpacing;
        int bedAlertY = shoutY + rowSpacing;
        int headerToggleY = bedAlertY + rowSpacing;

        ModConfig cfg = ModConfig.getInstance();

        this.modToggleButton = new GuiButton(6, toggleX, modToggleY, singleButtonWidth, buttonHeight, formatModToggleLabel(cfg.isModEnabled()));
        this.buttonList.add(this.modToggleButton);

        this.buttonList.add(new GuiButton(9, toggleX, statColumnsY, singleButtonWidth, buttonHeight, "Stat Columns..."));

        this.buttonList.add(new GuiButton(10, toggleX, shoutY, singleButtonWidth, buttonHeight, "Shout Settings..."));

        this.bedAlertButton = new GuiButton(11, toggleX, bedAlertY, singleButtonWidth, buttonHeight, formatBedAlertLabel(cfg.isBedAlertEnabled()));
        this.buttonList.add(this.bedAlertButton);

        this.headerFooterButton = new GuiButton(5, toggleX, headerToggleY, singleButtonWidth, buttonHeight, formatHeaderFooterLabel(cfg.isRenderHeaderFooterEnabled()));
        this.buttonList.add(this.headerFooterButton);

        int halfWidth = 98;
        int buttonSpacing = 4;
        int apiRowWidth = halfWidth * 2 + buttonSpacing;
        int apiStartX = centerX - apiRowWidth / 2;
        int apiButtonY = headerToggleY + rowSpacing;

        this.buttonList.add(new GuiButton(7, apiStartX, apiButtonY, halfWidth, buttonHeight, "Stats Source..."));
        this.buttonList.add(new GuiButton(8, apiStartX + halfWidth + buttonSpacing, apiButtonY, halfWidth, buttonHeight, "Blacklists..."));
    }

    @Override
    protected void actionPerformed(GuiButton button) {
        ModConfig cfg = ModConfig.getInstance();
        if (button.id == 5) {
            boolean newValue = !cfg.isRenderHeaderFooterEnabled();
            cfg.setRenderHeaderFooterEnabled(newValue);
            cfg.save();
            if (this.headerFooterButton != null) {
                this.headerFooterButton.displayString = formatHeaderFooterLabel(newValue);
            }

            TabStats instance = TabStats.getTabStats();
            if (instance != null) {
                GameOverlayListener overlayListener = instance.getGameOverlayListener();
                if (overlayListener != null) {
                    StatsTab statsTab = overlayListener.getStatsTab();
                    if (statsTab != null) {
                        statsTab.setRenderHeaderFooter(newValue);
                    }
                }
            }

        } else if (button.id == 6) {
            boolean newValue = !cfg.isModEnabled();
            cfg.setModEnabled(newValue);
            cfg.save();

            if (this.modToggleButton != null) {
                this.modToggleButton.displayString = formatModToggleLabel(newValue);
            }

            TabStats instance = TabStats.getTabStats();
            if (instance != null) {
                instance.applyModEnabled(newValue);
            }

        } else if (button.id == 11) {
            boolean newValue = !cfg.isBedAlertEnabled();
            cfg.setBedAlertEnabled(newValue);
            cfg.save();
            this.bedAlertButton.displayString = formatBedAlertLabel(newValue);
        } else if (button.id == 9) {
            Minecraft.getMinecraft().displayGuiScreen(new StatColumnsGui(this));
        } else if (button.id == 10) {
            Minecraft.getMinecraft().displayGuiScreen(new ShoutSettingsGui(this));
        } else if (button.id == 7) {
            Minecraft.getMinecraft().displayGuiScreen(new StatsSourceGui(this));
        } else if (button.id == 8) {
            Minecraft.getMinecraft().displayGuiScreen(new BlacklistSourcesGui(this));
        }
    }

    @Override
    protected void keyTyped(char typedChar, int keyCode) {
        if (keyCode == 1) {
            Minecraft.getMinecraft().displayGuiScreen(null);
            return;
        }
        super.keyTyped(typedChar, keyCode);
    }

    @Override
    public void drawScreen(int mouseX, int mouseY, float partialTicks) {
        this.drawDefaultBackground();
        drawCenteredString(this.fontRendererObj, "TabStats", this.width / 2, this.titleY, 0xFFFFFF);
        super.drawScreen(mouseX, mouseY, partialTicks);
    }

    private String formatHeaderFooterLabel(boolean enabled) {
        return "Header/Footer: " + (enabled ? ChatColor.GREEN + "Enabled" : ChatColor.RED + "Disabled");
    }

    private String formatBedAlertLabel(boolean enabled) {
        return "Bed Alert: " + (enabled ? ChatColor.GREEN + "Enabled" : ChatColor.RED + "Disabled");
    }

    private String formatModToggleLabel(boolean enabled) {
        return "Mod: " + (enabled ? ChatColor.GREEN + "Enabled" : ChatColor.RED + "Disabled");
    }
}
