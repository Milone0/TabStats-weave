package tabstats;

import tabstats.command.CommandBus;
import tabstats.command.GameStatsCommand;
import tabstats.command.TabStatsCommand;
import tabstats.config.ModConfig;
import tabstats.event.EventBus;
import tabstats.listener.AutoClaimListener;
import tabstats.listener.AutoRequeueListener;
import tabstats.listener.AutoShoutListener;
import tabstats.listener.BedAlertListener;
import tabstats.listener.ObsidianAlertListener;
import tabstats.listener.ChatListener;
import tabstats.listener.EncounterListener;
import tabstats.listener.GameOverlayListener;
import tabstats.listener.GuiOpenListener;
import tabstats.listener.InputListener;
import tabstats.listener.NameCompletionListener;
import tabstats.recorder.RecorderListener;
import tabstats.playerapi.WorldLoader;
import tabstats.playerapi.api.BedwarsMapPage;
import tabstats.util.HypixelServer;

import java.util.Arrays;

public class TabStats {
    private static TabStats tabStats;
    private WorldLoader statWorld;
    private GameOverlayListener gameOverlayListener;

    /**
     * Called once by {@link tabstats.event.GameHooks}, at the end of {@code Minecraft.startGame()}: the game has
     * its settings and its screen by then. Before that {@code Minecraft.getMinecraft()} is still null.
     */
    public static void start() {
        tabStats = new TabStats();
        tabStats.load();
    }

    private void load() {
        ModConfig.getInstance().init();
        BedwarsMapPage.load();

        this.statWorld = new WorldLoader();
        this.gameOverlayListener = new GameOverlayListener();
        // They are called in this order, and the ChatListener keeps the GameState that the others read
        this.registerListeners(new RecorderListener(), new ChatListener(), statWorld, gameOverlayListener, new GuiOpenListener(),
                new InputListener(), new AutoShoutListener(), new BedAlertListener(),
                new ObsidianAlertListener(), new EncounterListener(), new AutoClaimListener(),
                new NameCompletionListener(), new AutoRequeueListener());

        this.applyModEnabled(ModConfig.getInstance().isModEnabled());

        // Behind the listeners: the ChatListener also reads the commands, and one of them keeps Tab from the server
        CommandBus commands = new CommandBus();
        commands.register(new TabStatsCommand());
        commands.register(GameStatsCommand.all().toArray(new GameStatsCommand[0]));
        EventBus.subscribe(commands);
    }

    private void registerListeners(Object... listeners) {
        Arrays.stream(listeners).forEachOrdered(EventBus::subscribe);
    }

    public static TabStats getTabStats() {
        return tabStats;
    }

    public WorldLoader getStatWorld() {
        return statWorld;
    }

    public GameOverlayListener getGameOverlayListener() {
        return gameOverlayListener;
    }

    /**
     * Whether the mod does anything right now: switched on in the menu, and connected to Hypixel.
     * Off Hypixel it disables itself without touching the setting, so it is back on the next join.
     */
    public static boolean isActive() {
        return ModConfig.getInstance().isModEnabled() && HypixelServer.isOnHypixel();
    }

    public void applyModEnabled(boolean enabled) {
        boolean active = enabled && HypixelServer.isOnHypixel();
        if (this.gameOverlayListener != null) {
            this.gameOverlayListener.setModEnabled(active);
        }

        // When re-enabling, refresh the display to show current lobby
        // When disabling, just stop processing - preserve cache for future use
        if (active && this.statWorld != null) {
            this.statWorld.rerenderTabList();
        }
    }
}
