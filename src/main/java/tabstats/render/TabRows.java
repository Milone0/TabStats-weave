package tabstats.render;

import com.google.common.collect.ComparisonChain;
import com.google.common.collect.Ordering;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.util.IChatComponent;
import net.minecraft.world.WorldSettings;
import tabstats.TabStats;
import tabstats.playerapi.ChatRevealedPlayer;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.StatWorld;
import tabstats.playerapi.api.stats.Stat;
import tabstats.render.TabRow.LookupState;
import tabstats.util.ChatColor;
import tabstats.util.PlayerNames;
import tabstats.util.StatFormatting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;

/**
 * Who is in the tab list, in what order, and what each row says. {@link StatsTab} only draws the
 * outcome. Client thread.
 */
final class TabRows {
    private static final Ordering<NetworkPlayerInfo> PLAYER_ORDERING = Ordering.from(new PlayerComparator());
    private static final int MAX_TAB_PLAYERS = 80;

    private final Minecraft mc;
    /** The name the vanilla tab list would show, asked of the list itself. */
    private final Function<NetworkPlayerInfo, String> vanillaName;
    /** Tab entries the mod makes up for players that only chat revealed, keyed by their UUID. */
    private final Map<UUID, NetworkPlayerInfo> syntheticInfos = new HashMap<>();

    TabRows(Minecraft mc, Function<NetworkPlayerInfo, String> vanillaName) {
        this.mc = mc;
        this.vanillaName = vanillaName;
    }

    /**
     * Every row of the list as it stands right now, top to bottom.
     *
     * @param sortKey the stat each team is sorted by, highest first, or null to keep them sorted
     *                by name
     */
    List<TabRow> collect(StatWorld statWorld, String gamemode, LiveStats live, String sortKey) {
        List<NetworkPlayerInfo> playerList = collectEligiblePlayers(this.mc.thePlayer.sendQueue, statWorld);
        Map<UUID, ChatRevealedPlayer> chatRows = appendChatRevealed(playerList, statWorld);

        playerList = playerList.subList(0, Math.min(playerList.size(), MAX_TAB_PLAYERS));
        List<TabRow> rows = new ArrayList<>(playerList.size());
        for (NetworkPlayerInfo playerInfo : playerList) {
            rows.add(resolveRow(playerInfo, statWorld, chatRows, gamemode, live));
        }
        if (sortKey != null) {
            sortWithinTeams(rows, sortKey);
        }
        return rows;
    }

    /**
     * The server-listed players the tab draws a row for, sorted by team as the tab sorts them
     * before any stat sorting. Chat-revealed players are not part of it. Call on the client thread.
     */
    List<NetworkPlayerInfo> listedPlayers() {
        if (this.mc.thePlayer == null || this.mc.thePlayer.sendQueue == null) {
            return Collections.emptyList();
        }

        TabStats tabStats = TabStats.getTabStats();
        StatWorld statWorld = tabStats == null ? null : tabStats.getStatWorld();
        return collectEligiblePlayers(this.mc.thePlayer.sendQueue, statWorld);
    }

    private List<NetworkPlayerInfo> collectEligiblePlayers(NetHandlerPlayClient netHandler, StatWorld statWorld) {
        List<NetworkPlayerInfo> sortedPlayers = PLAYER_ORDERING.sortedCopy(netHandler.getPlayerInfoMap());
        List<NetworkPlayerInfo> filtered = new ArrayList<>(sortedPlayers.size());
        for (NetworkPlayerInfo info : sortedPlayers) {
            if (isEligiblePlayer(info, statWorld)) {
                filtered.add(info);
            }
        }
        return withoutCopies(filtered);
    }

    /**
     * Without the copies of a player that Hypixel lists after a win, dozens at once: they have the
     * player's name, and with it their stats, but version 2 UUIDs. Should the player be gone, one
     * of them stays.
     */
    static List<NetworkPlayerInfo> withoutCopies(List<NetworkPlayerInfo> players) {
        Set<String> names = new HashSet<>();
        for (NetworkPlayerInfo info : players) {
            if (info.getGameProfile().getId().version() != 2) {
                names.add(info.getGameProfile().getName());
            }
        }

        List<NetworkPlayerInfo> kept = new ArrayList<>(players.size());
        for (NetworkPlayerInfo info : players) {
            if (info.getGameProfile().getId().version() != 2 || names.add(info.getGameProfile().getName())) {
                kept.add(info);
            }
        }
        return kept;
    }

    private boolean isEligiblePlayer(NetworkPlayerInfo playerInfo, StatWorld statWorld) {
        GameProfile profile = playerInfo.getGameProfile();
        if (profile == null) {
            return false;
        }

        UUID playerUuid = profile.getId();
        if (playerUuid == null) {
            return false;
        }

        int uuidVersion = playerUuid.version();
        if (uuidVersion != 4 && uuidVersion != 1 && uuidVersion != 2) {
            return false;
        }

        if (uuidVersion == 2) {
            if (statWorld == null || statWorld.getPlayerByUUID(playerUuid) == null) {
                return false;
            }
        }

        String strippedName = ChatColor.stripColor(this.vanillaName.apply(playerInfo));
        if (strippedName != null && strippedName.trim().startsWith("[NPC]")) {
            return false;
        }

        return PlayerNames.isValid(profile.getName(), playerUuid);
    }

    /**
     * Appends a row for every player that is only known from chat. A pre-game lobby hides who is
     * in it, so a name written in chat is the only thing that puts that player on the list - which
     * is the point: their stats are visible while leaving the lobby is still an option.
     *
     * @return the appended rows keyed by UUID, so {@link #resolveRow} can tell them apart from real
     *         tab entries
     */
    private Map<UUID, ChatRevealedPlayer> appendChatRevealed(List<NetworkPlayerInfo> playerList, StatWorld statWorld) {
        if (statWorld == null) {
            this.syntheticInfos.clear();
            return Collections.emptyMap();
        }

        List<ChatRevealedPlayer> revealed = statWorld.getChatRevealedPlayers();
        if (revealed.isEmpty()) {
            this.syntheticInfos.clear();
            return Collections.emptyMap();
        }

        Set<UUID> presentIds = new HashSet<>();
        Set<String> presentNames = new HashSet<>();
        for (NetworkPlayerInfo info : playerList) {
            GameProfile profile = info.getGameProfile();
            if (profile == null) {
                continue;
            }

            if (profile.getId() != null) {
                presentIds.add(profile.getId());
            }

            if (profile.getName() != null) {
                presentNames.add(profile.getName().toLowerCase(Locale.ROOT));
            }
        }

        Map<UUID, ChatRevealedPlayer> rows = new HashMap<>();
        for (ChatRevealedPlayer player : revealed) {
            UUID uuid = player.getUuid();
            String playerName = player.getName();
            if (uuid == null || playerName == null) {
                continue;
            }

            /*
             * The server lists them itself now, so it has stopped hiding them - which is what
             * happens the moment the game starts. Retire the reveal and let their own tab entry,
             * drawn above with the server's formatting, take over.
             */
            if (presentIds.contains(uuid) || presentNames.contains(playerName.toLowerCase(Locale.ROOT))) {
                statWorld.hideFromChat(playerName);
                continue;
            }

            playerList.add(syntheticInfo(uuid, playerName));
            rows.put(uuid, player);
        }

        this.syntheticInfos.keySet().retainAll(rows.keySet());
        return rows;
    }

    private NetworkPlayerInfo syntheticInfo(UUID uuid, String name) {
        NetworkPlayerInfo info = this.syntheticInfos.get(uuid);
        if (info == null) {
            info = new NetworkPlayerInfo(new GameProfile(uuid, name));
            this.syntheticInfos.put(uuid, info);
        }

        return info;
    }

    /**
     * Chat-revealed players have no tab entry and therefore no team prefix to preserve, so their
     * name is drawn from the API rank instead.
     */
    private static String formatChatRevealedName(HPlayer hPlayer, ChatRevealedPlayer row) {
        if (!row.hasRealProfile()) {
            /* Nobody owns that name, so there are no stats to wait for either. */
            return HPlayer.NICK_TAG + ChatColor.WHITE + row.getName();
        }

        if (hPlayer == null) {
            /* Stats are still on their way in. */
            return ChatColor.GRAY + row.getName();
        }

        return hPlayer.getRankedName();
    }

    /** Looks a row's player up once per frame. Spectators get no stats, only their name. */
    private TabRow resolveRow(NetworkPlayerInfo playerInfo, StatWorld statWorld, Map<UUID, ChatRevealedPlayer> chatRows, String gamemode, LiveStats live) {
        GameProfile gameProfile = playerInfo.getGameProfile();
        ChatRevealedPlayer chatRow = chatRows.get(gameProfile.getId());
        if (playerInfo.getGameType() == WorldSettings.GameType.SPECTATOR) {
            return new TabRow(playerInfo, null, chatRow, Collections.<String, Stat>emptyMap(), spectatorName(playerInfo), teamOf(playerInfo), LookupState.DONE);
        }

        HPlayer hPlayer = null;
        if (statWorld != null) {
            IChatComponent displayName = playerInfo.getDisplayName();
            hPlayer = statWorld.getPlayerByIdentity(
                    gameProfile.getId(),
                    displayName != null ? displayName.getFormattedText() : null,
                    gameProfile.getName()
            );
        }

        // Only the current gamemode's stats: someone without any shows just their name
        Map<String, Stat> stats = hPlayer == null || gamemode == null
                ? Collections.<String, Stat>emptyMap()
                : hPlayer.getGameStatsByKey(gamemode);

        stats = live.addTo(stats, playerInfo, hPlayer, chatRow);

        boolean loading = statWorld != null && gameProfile.getId() != null && statWorld.isLoading(gameProfile.getId());
        return new TabRow(playerInfo, hPlayer, chatRow, stats, displayName(playerInfo, hPlayer, chatRow),
                teamOf(playerInfo), lookupState(hPlayer, loading));
    }

    /**
     * Where a player's stats lookup stands, as far as the row has to show it.
     *
     * <ul>
     *   <li>Loading only for a first load: a reload keeps the stats of the last game on screen
     *       meanwhile. A player that was never looked up - no entity in range yet - is not
     *       loading either, or the row could wait for good.</li>
     *   <li>Failed when the lookup gave up: that leaves a bare entry without any game data. A
     *       nick is bare as well, but says so in its name, and a failed reload keeps the old
     *       stats, so neither counts.</li>
     * </ul>
     */
    static LookupState lookupState(HPlayer hPlayer, boolean loading) {
        if (hPlayer == null) {
            return loading ? LookupState.LOADING : LookupState.DONE;
        }

        return !hPlayer.isNicked() && !hPlayer.hasGameData() ? LookupState.FAILED : LookupState.DONE;
    }

    /**
     * A spectator's name, italic like vanilla draws it. Without its colours: a colour code ends
     * the italics, and the row is drawn see-through anyway.
     */
    private String spectatorName(NetworkPlayerInfo playerInfo) {
        String stripped = ChatColor.stripColor(this.vanillaName.apply(playerInfo));
        return ChatColor.ITALIC + (stripped == null ? "" : stripped);
    }

    /**
     * The name a row shows. Kept as the server sent it, team colours included, unless it cannot be
     * read or belongs to a nick.
     */
    private String displayName(NetworkPlayerInfo playerInfo, HPlayer hPlayer, ChatRevealedPlayer chatRow) {
        if (chatRow != null) {
            return formatChatRevealedName(hPlayer, chatRow);
        }

        String name = this.vanillaName.apply(playerInfo);
        if (hPlayer == null) {
            return name;
        }

        if (hPlayer.isNicked()) {
            return nickedName(playerInfo);
        }

        if (name.contains(ChatColor.OBFUSCATE.toString())) {
            /* Obfuscated names are unreadable, so rebuild them - but keep the team color. */
            ScorePlayerTeam liveTeam = playerInfo.getPlayerTeam();
            String teamPrefix = liveTeam != null ? liveTeam.getColorPrefix() : "";
            String color = teamPrefix.isEmpty() ? hPlayer.getPlayerRankColor() : teamPrefix;
            return color + hPlayer.getPlayerName();
        }

        return name;
    }

    /* Name of a nicked player: the tag stays white, but the nick itself keeps the team color so teams stay readable. */
    private static String nickedName(NetworkPlayerInfo playerInfo) {
        ScorePlayerTeam team = playerInfo.getPlayerTeam();
        String teamPrefix = team != null ? team.getColorPrefix() : "";
        String teamSuffix = team != null ? team.getColorSuffix() : "";
        String nameColor = teamPrefix.isEmpty() ? ChatColor.WHITE.toString() : teamPrefix;
        return HPlayer.NICK_TAG + nameColor + playerInfo.getGameProfile().getName() + teamSuffix;
    }

    /**
     * Sorts each team by a stat, highest first; the teams themselves keep their order, and so do
     * the spectators at the end. Whoever shows no number for it - still loading, a nick, a "-" -
     * goes to the bottom of their team, in the order they had. Chat-revealed players have no team,
     * so they are sorted in with the others that have none, as in a pre-game lobby.
     */
    static void sortWithinTeams(List<TabRow> rows, final String sortKey) {
        final Map<String, Integer> teamOrder = new HashMap<>();
        for (TabRow row : rows) {
            if (!teamOrder.containsKey(row.team)) {
                teamOrder.put(row.team, teamOrder.size());
            }
        }

        // Stable, so equal values keep the name order they came in
        Collections.sort(rows, new Comparator<TabRow>() {
            @Override
            public int compare(TabRow a, TabRow b) {
                int byTeam = Integer.compare(teamOrder.get(a.team), teamOrder.get(b.team));
                if (byTeam != 0) {
                    return byTeam;
                }

                double valueA = StatFormatting.number(a.stats.get(sortKey));
                double valueB = StatFormatting.number(b.stats.get(sortKey));
                if (Double.isNaN(valueA) || Double.isNaN(valueB)) {
                    // Known values first, unknown ones after them
                    return Boolean.compare(Double.isNaN(valueA), Double.isNaN(valueB));
                }

                return Double.compare(valueB, valueA);
            }
        });
    }

    /** What a row is grouped by when sorting: its team, with all spectators as one more. */
    private static String teamOf(NetworkPlayerInfo playerInfo) {
        if (playerInfo.getGameType() == WorldSettings.GameType.SPECTATOR) {
            // Cannot clash with a team name: those never hold a control character
            return "\u0000spectators";
        }

        ScorePlayerTeam team = playerInfo.getPlayerTeam();
        return team == null ? "" : team.getRegisteredName();
    }

    private static class PlayerComparator implements Comparator<NetworkPlayerInfo> {
        private PlayerComparator() {
        }

        public int compare(NetworkPlayerInfo p_compare_1_, NetworkPlayerInfo p_compare_2_) {
            ScorePlayerTeam scoreplayerteam = p_compare_1_.getPlayerTeam();
            ScorePlayerTeam scoreplayerteam1 = p_compare_2_.getPlayerTeam();
            return ComparisonChain.start().compareTrueFirst(p_compare_1_.getGameType() != WorldSettings.GameType.SPECTATOR, p_compare_2_.getGameType() != WorldSettings.GameType.SPECTATOR).compare(scoreplayerteam != null ? scoreplayerteam.getRegisteredName() : "", scoreplayerteam1 != null ? scoreplayerteam1.getRegisteredName() : "").compare(p_compare_1_.getGameProfile().getName(), p_compare_2_.getGameProfile().getName()).result();
        }
    }
}
