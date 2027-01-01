package tabstats.shout;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldSettings;
import tabstats.TabStats;
import tabstats.listener.GameOverlayListener;
import tabstats.playerapi.ChatRevealedPlayer;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.StatWorld;
import tabstats.playerapi.api.BlacklistTags;
import tabstats.render.StatsTab;
import tabstats.util.GameState;
import tabstats.util.GameTeams;
import tabstats.util.PlayerNames;
import tabstats.util.SessionStats;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.UUID;

/**
 * The tab list as it stands right now: every player it shows, in its order, with their team.
 * Spectators without a team are left out - in Bed Wars that is everyone already finally killed.
 * Read it on the client thread.
 */
public final class TabSnapshot {
    private final List<ShoutPlayer> players;
    private final String ownTeam;

    TabSnapshot(List<ShoutPlayer> players, String ownTeam) {
        this.players = players;
        this.ownTeam = ownTeam;
    }

    public static TabSnapshot take(String gamemode) {
        Minecraft mc = Minecraft.getMinecraft();
        TabStats tabStats = TabStats.getTabStats();
        StatWorld statWorld = tabStats == null ? null : tabStats.getStatWorld();
        GameOverlayListener overlay = tabStats == null ? null : tabStats.getGameOverlayListener();
        StatsTab statsTab = overlay == null ? null : overlay.getStatsTab();
        if (mc == null || mc.thePlayer == null || statWorld == null || statsTab == null) {
            return new TabSnapshot(Collections.<ShoutPlayer>emptyList(), null);
        }

        // Known also while the player waits to respawn or is out, when the tab has no team for them or does not list them
        String ownTeam = GameState.get().getOwnTeam();
        List<ShoutPlayer> players = new ArrayList<>();
        Set<UUID> listedIds = new HashSet<>();
        Set<String> listedNames = new HashSet<>();

        for (NetworkPlayerInfo info : statsTab.listedPlayers()) {
            GameProfile profile = info.getGameProfile();
            listedIds.add(profile.getId());
            listedNames.add(profile.getName().toLowerCase(Locale.ROOT));

            String team = GameTeams.teamOf(info);
            boolean self = SessionStats.isSelf(profile);
            if (self) {
                ownTeam = team != null ? team : ownTeam;
                // Without one once they are out, as anybody else who only watches
                team = team != null ? team : GameState.get().getTeam();
            }

            if (info.getGameType() == WorldSettings.GameType.SPECTATOR && team == null) {
                continue;
            }

            IChatComponent displayName = info.getDisplayName();
            HPlayer player = statWorld.getPlayerByIdentity(profile.getId(),
                    displayName != null ? displayName.getFormattedText() : null, profile.getName());
            players.add(ShoutPlayer.of(profile.getName(), team, self, player, gamemode, PlayerNames.isNick(profile.getId())));
        }

        /* The pre-game lobby: players the server hides, known only from what they wrote. */
        for (ChatRevealedPlayer revealed : statWorld.getChatRevealedPlayers()) {
            String name = revealed.getName();
            if (name == null || revealed.getUuid() == null || listedIds.contains(revealed.getUuid())
                    || listedNames.contains(name.toLowerCase(Locale.ROOT))) {
                continue;
            }
            players.add(read(statWorld, revealed, gamemode));
        }

        return new TabSnapshot(Collections.unmodifiableList(players), ownTeam);
    }

    /**
     * The players of a pre-game lobby known from the chat alone. The others its tab lists are the
     * player's own party, or have made-up names.
     */
    public static List<ShoutPlayer> revealed(String gamemode) {
        TabStats tabStats = TabStats.getTabStats();
        StatWorld statWorld = tabStats == null ? null : tabStats.getStatWorld();
        List<ShoutPlayer> players = new ArrayList<>();
        if (statWorld != null) {
            for (ChatRevealedPlayer revealed : statWorld.getChatRevealedPlayers()) {
                if (revealed.getName() != null && revealed.getUuid() != null) {
                    String identity = revealed.getUuid().toString();
                    players.add(read(statWorld, revealed, gamemode)
                            .withTags(BlacklistTags.kindsOf(identity), BlacklistTags.describe(identity)));
                }
            }
        }
        return players;
    }

    private static ShoutPlayer read(StatWorld statWorld, ChatRevealedPlayer revealed, String gamemode) {
        HPlayer player = statWorld.getPlayerByIdentity(revealed.getUuid(), revealed.getName());
        return ShoutPlayer.of(revealed.getName(), null, false, player, gamemode, !revealed.hasRealProfile());
    }

    public List<ShoutPlayer> getPlayers() {
        return this.players;
    }

    /** The team of the player themselves, or null outside a game. */
    public String getOwnTeam() {
        return this.ownTeam;
    }

    /** The teams that still have someone alive, in tab order. */
    public Set<String> getTeams() {
        Set<String> teams = new LinkedHashSet<>();
        for (ShoutPlayer player : this.players) {
            if (player.getTeam() != null) {
                teams.add(player.getTeam());
            }
        }
        return teams;
    }

    /** Whether the stats of everyone shown have arrived, nicks counting as arrived. */
    public boolean allLoaded() {
        for (ShoutPlayer player : this.players) {
            if (!player.isLoaded()) {
                return false;
            }
        }
        return true;
    }

    /** Whether the blacklists answered for everyone they were asked about. */
    public boolean allTagsKnown() {
        for (ShoutPlayer player : this.players) {
            if (player.isTagPending()) {
                return false;
            }
        }
        return true;
    }

    /** A shown player by name, ignoring case, or null. */
    public ShoutPlayer find(String name) {
        for (ShoutPlayer player : this.players) {
            if (player.getName().equalsIgnoreCase(name)) {
                return player;
            }
        }
        return null;
    }
}
