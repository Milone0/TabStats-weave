package tabstats.playerapi;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.util.IChatComponent;
import tabstats.TabStats;
import tabstats.listener.GameOverlayListener;
import tabstats.util.ChatColor;
import tabstats.util.Gamemodes;
import tabstats.util.HypixelLocation;
import tabstats.util.LobbyParties;
import tabstats.util.PartyTracker;
import tabstats.util.PlayerNames;
import tabstats.util.SessionStats;
import tabstats.util.TabList;
import net.weavemc.api.event.SubscribeEvent;
import net.weavemc.api.event.TickEvent;
import net.minecraft.world.World;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

public class WorldLoader extends StatWorld {
    private final Minecraft mc = Minecraft.getMinecraft();
    private World lastObservedWorld;
    private boolean lastModEnabled = TabStats.isActive();

    public boolean loadOrRender(EntityPlayer player) {
        if (player == null) return false;

        UUID uuid = player.getUniqueID();
        if (uuid == null) {
            return false;
        }

        String baseName = player.getName();
        if (!PlayerNames.isValid(baseName)) {
            return false;
        }

        IChatComponent displayComponent = player.getDisplayName();
        if (displayComponent != null) {
            String stripped = ChatColor.stripColor(displayComponent.getFormattedText());
            if (stripped != null && stripped.trim().startsWith("[NPC]")) {
                return false;
            }
        }

        // Allow only UUID versions we care about: 4 (real), 2 (lobby/replay), 1 (nicked). Version 3 = holograms/NPCs.
        int version = uuid.version();
        return version == 4 || version == 2 || version == 1;
    }

    /** Version 1 UUIDs are always nicked on Hypixel, so there is nothing to ask the API. */
    private void markNicked(EntityPlayer entityPlayer) {
        UUID uuid = entityPlayer.getUniqueID();
        HPlayer hPlayer = new HPlayer(uuid, entityPlayer.getName());
        hPlayer.setNicked(true);
        this.addPlayer(uuid, hPlayer);
        this.loads.release(uuid);
    }

    /* populates and checks the stat world player cache every client tick */
    @SubscribeEvent
    public void onClientTick(TickEvent.Post event) {
        /* Ahead of every gate below: the stat commands work wherever the player is. */
        PartyTracker.tick();

        /*
         * Switched off, or not on Hypixel. Coming back is a world change like any other, so the
         * location is asked again then.
         */
        if (!TabStats.isActive()) {
            // Just reset scroll when disabling, preserve cache
            if (lastModEnabled) {
                resetTabScroll();
            }
            lastModEnabled = false;
            return;
        }

        lastModEnabled = true;
        World currentWorld = mc.theWorld;

        if (currentWorld != lastObservedWorld) {
            lastObservedWorld = currentWorld;
            // A new world is a new Hypixel server, so where we are has to be asked again.
            HypixelLocation.reset();
            // Only reset scroll position on world change, preserve cache
            resetTabScroll();
            // A new game: the cached stats are kept on screen but loaded again
            this.startNewWorld();
        }

        if (mc.theWorld == null || mc.thePlayer == null) {
            return;
        }

        HypixelLocation.tick();

        /*
         * Lobbies resolve to no gamemode. Nothing would be rendered there, so nothing is fetched
         * either - a full lobby would otherwise burn a three-digit number of API calls for stats
         * that never reach the screen.
         */
        if (!Gamemodes.inSupportedGame()) {
            return;
        }

        revealOwnParty();

        boolean added = false;
        for (EntityPlayer entityPlayer : mc.theWorld.playerEntities) {
            UUID uuid = entityPlayer.getUniqueID();
            if (uuid == null) {
                continue;
            }

            // The cheap checks first: nearly every player is already cached or on its way
            HPlayer known = this.getWorldPlayers().get(uuid);
            if (known != null) {
                // Stats from an earlier game - a winstreak is only worth showing if it is current
                if (this.claimRefresh(uuid, known)) {
                    this.fetchStats(entityPlayer);
                }
                continue;
            }

            if (this.loads.isClaimed(uuid)) {
                continue;
            }

            if (!loadOrRender(entityPlayer) || !this.loads.claim(uuid)) {
                continue;
            }

            if (uuid.version() == 1) {
                this.markNicked(entityPlayer);
            } else {
                this.fetchStats(entityPlayer);
            }
            added = true;
        }

        if (added) {
            checkCacheSize();
        }
    }

    /**
     * A pre-game lobby gives a nicked party member no usable tab entry, so the name from their join
     * line is revealed like a name written in chat: a nick shows up as [NICKED], anyone else with
     * their stats. A member the server does list is drawn from that entry and needs nothing.
     */
    private void revealOwnParty() {
        LobbyParties parties = LobbyParties.get();
        parties.enterWorld(mc.theWorld);
        List<String> names = parties.takeOwnPartyNames(HypixelLocation.teamSize(),
                name -> SessionStats.get().isOwn(name, mc.thePlayer.getName()),
                System.currentTimeMillis(), TabList::lists);
        for (String name : names) {
            if (!TabList.lists(name)) {
                this.revealFromChat(name);
            }
        }
    }

    /**
     * Past the bound, keeps only the players that are in this world or in the tab list (and the chat
     * reveals). The tab also lists players too far away to have an entity, and those would not be
     * loaded again until they come near.
     */
    private void checkCacheSize() {
        if (getWorldPlayers().size() <= MAX_CACHED_PLAYERS) {
            return;
        }

        Set<UUID> present = new HashSet<>();
        for (EntityPlayer player : mc.theWorld.playerEntities) {
            present.add(player.getUniqueID());
        }
        for (NetworkPlayerInfo info : mc.thePlayer.sendQueue.getPlayerInfoMap()) {
            present.add(info.getGameProfile().getId());
        }
        retainPlayers(present);
    }

    private void resetTabScroll() {
        TabStats instance = TabStats.getTabStats();
        if (instance == null) {
            return;
        }

        GameOverlayListener overlayListener = instance.getGameOverlayListener();
        if (overlayListener == null || overlayListener.getStatsTab() == null) {
            return;
        }

        overlayListener.getStatsTab().resetScroll();
    }
}
