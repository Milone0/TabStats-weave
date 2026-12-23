package tabstats.render;

import tabstats.TabStats;
import tabstats.config.StatColumnLayout;
import tabstats.playerapi.ChatRevealedPlayer;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.PingCache;
import tabstats.playerapi.StatWorld;
import tabstats.listener.GameOverlayListener;
import tabstats.playerapi.api.stats.Stat;
import tabstats.playerapi.api.stats.StatString;
import tabstats.util.ChatColor;
import tabstats.util.Encounters;
import tabstats.util.HealthLabels;
import tabstats.util.HypixelLocation;
import tabstats.util.LobbyParties;
import tabstats.util.PlayerNames;
import tabstats.util.SessionStats;
import tabstats.util.StatFormatting;
import com.google.common.collect.ComparisonChain;
import com.google.common.collect.Ordering;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.GuiPlayerTabOverlay;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.network.NetHandlerPlayClient;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EnumPlayerModelParts;
import net.minecraft.scoreboard.IScoreObjectiveCriteria;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.ScorePlayerTeam;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import net.minecraft.world.WorldSettings;
import org.apache.commons.lang3.StringUtils;
import org.apache.commons.lang3.text.WordUtils;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

public class StatsTab extends GuiPlayerTabOverlay {
    private static final Ordering<NetworkPlayerInfo> PLAYER_ORDERING = Ordering.from(new StatsTab.PlayerComparator());
    private static final int MAX_TAB_PLAYERS = 80;
    /** The widest the name column gets: the longest rank in front of the longest name. */
    private static final String MAX_RANK_SAMPLE = ChatColor.BOLD + "[YOUTUBE] WWWWWWWWWWWWWWWW";
    private static final String NAME_HEADER = ChatColor.BOLD + "NAME";
    /** See-through white, the colour vanilla draws spectators' names in. */
    private static final int SPECTATOR_COLOR = 0x90FFFFFF;
    /** The faint white behind each row, and behind the column headers. */
    private static final int ROW_COLOR = 0x20FFFFFF;
    /** Twice as strong, behind the client player's own row, so it is found at a glance. */
    private static final int OWN_ROW_COLOR = 0x40FFFFFF;
    /** How long each step of the loading dots stays on screen. */
    private static final long LOADING_FRAME_MS = 400L;
    /** The loading dots at their longest; shorter steps are cut from its end. */
    private static final String LOADING_DOTS = ChatColor.DARK_GRAY + "...";
    /** Space after the name column and each stat column, so neighbouring columns do not touch. */
    private static final int COLUMN_GAP = 10;
    /** The height of a heart in the vanilla icons texture. */
    private static final int HEART_SIZE = 9;
    /** Shown in place of the stats of a player whose lookup gave up. */
    private static final String FAILED_MARK = ChatColor.GRAY + "?";
    private final Minecraft mc;
    private final GuiIngame guiIngame;
    private IChatComponent footer;
    private IChatComponent header;
    /** The amount of time since the playerlist was opened (went from not being rendered, to being rendered) */
    private long lastTimeOpened;
    private boolean renderHeaderFooter = true;
    private final int entryHeight = 12;
    private final int backgroundBorderSize = 12;
    public static final int headSize = 12;
    
    private final TabScroll scroll = new TabScroll();
    /** When this list was last drawn, so the scroll wheel only acts while it is on screen. */
    private long lastRenderedAt;
    /** Tab entries the mod makes up for players that only chat revealed, keyed by their UUID. */
    private final Map<UUID, NetworkPlayerInfo> syntheticInfos = new HashMap<>();
    /** Pixel widths of stat values. They hardly change between frames, and measuring is not free. */
    private final Map<String, Integer> textWidths = new HashMap<>();
    private static final int MAX_CACHED_WIDTHS = 4096;
    /** The vanilla copies of these are private, so the hearts animation keeps its own. */
    private boolean beingRendered;

    public StatsTab(Minecraft mcIn, GuiIngame guiIngameIn) {
        super(mcIn, guiIngameIn);
        this.mc = mcIn;
        this.guiIngame = guiIngameIn;
    }

    public void setRenderHeaderFooter(boolean renderHeaderFooterIn) {
        this.renderHeaderFooter = renderHeaderFooterIn;
    }

    @Override
    public void setHeader(IChatComponent headerIn) {
        super.setHeader(headerIn);
        this.header = headerIn;
    }

    @Override
    public void setFooter(IChatComponent footerIn) {
        super.setFooter(footerIn);
        this.footer = footerIn;
    }

    @Override
    public void resetFooterHeader() {
        super.resetFooterHeader();
        this.header = null;
        this.footer = null;
    }

    @Override
    public void updatePlayerList(boolean willBeRendered) {
        super.updatePlayerList(willBeRendered);
        if (willBeRendered && !this.beingRendered) {
            this.lastTimeOpened = Minecraft.getSystemTime();
        }
        this.beingRendered = willBeRendered;
    }
    
    /**
     * Calculates the maximum number of players that can fit on screen before overflow
     * @param screenHeight The height of the screen the list is laid out on, in its own units
     * @param startingY The Y position where player entries start
     * @param footerHeight Total pixel height reserved for the footer
     * @param footerSpacing Spacer between player entries and the footer
     * @return Maximum players that fit on screen
     */
    private int calculateMaxVisiblePlayers(int screenHeight, int startingY, int footerHeight, int footerSpacing) {
        // Available height = screen height - starting position - bottom padding and footer area
        int availableHeight = screenHeight - startingY - this.backgroundBorderSize - this.entryHeight - footerHeight - footerSpacing;

        if (availableHeight < 0) {
            availableHeight = 0;
        }

        // Calculate how many complete entries fit, minimum 1
        return Math.max(1, availableHeight / (this.entryHeight + 1));
    }
    
    /**
     * Handles mouse wheel input for scrolling
     * @param wheelDelta The scroll wheel delta (positive = scroll up, negative = scroll down)
     * @return true when the list is on screen and long enough to scroll, so the wheel belongs to
     *         it - and must not also switch the hotbar slot
     */
    public boolean handleMouseWheel(int wheelDelta) {
        return isShowing() && this.scroll.wheel(wheelDelta);
    }

    /** Whether this list was drawn a moment ago, i.e. the tab key is held in a supported game. */
    public boolean isShowing() {
        return Minecraft.getSystemTime() - this.lastRenderedAt < 250L;
    }

    /**
     * Resets scroll position to top
     */
    public void resetScroll() {
        this.scroll.reset();
    }
    
    /**
     * @param columns the stat columns to draw, in order. They come from the column layout rather
     *                than from anyone's stats, so the headers are there no matter whose stats
     *                have loaded, and each value is drawn under the column of the same name.
     * @param sortKey the stat each team is sorted by, highest first, or null to keep them sorted
     *                by name
     */
    public void renderNewPlayerlist(ScoreObjective scoreObjectiveIn, List<StatColumnLayout.Column> columns, String gamemode, String sortKey) {
        this.lastRenderedAt = Minecraft.getSystemTime();
        NetHandlerPlayClient netHandler = this.mc.thePlayer.sendQueue;
        StatWorld statWorld = TabStats.getTabStats().getStatWorld();
        List<NetworkPlayerInfo> playerList = collectEligiblePlayers(netHandler, statWorld);
        Map<UUID, ChatRevealedPlayer> chatRows = appendChatRevealed(playerList, statWorld);

        ScaledResolution scaledRes = new ScaledResolution(this.mc);
        int baseY = 20;
        int fontHeight = this.mc.fontRendererObj.FONT_HEIGHT;
        int textColor = ChatColor.WHITE.getRGB();

        playerList = playerList.subList(0, Math.min(playerList.size(), MAX_TAB_PLAYERS));
        int playerListSize = playerList.size();

        boolean preGame = inPreGameLobby();
        LiveColumns live = LiveColumns.of(columns, preGame, this.mc.theWorld == null ? null : this.mc.theWorld.getScoreboard());

        // Every row is resolved up front: the column widths, and the cache line, depend on all of them
        List<Row> rows = new ArrayList<>(playerListSize);
        for (NetworkPlayerInfo playerInfo : playerList) {
            rows.add(resolveRow(playerInfo, statWorld, chatRows, gamemode, live));
        }
        if (sortKey != null) {
            sortWithinTeams(rows, sortKey);
        }

        TextBlock headerBlock = createTextBlock(this.renderHeaderFooter ? this.header : null);
        String partyLine = preGame ? partyLine() : null;
        if (partyLine != null) {
            headerBlock = headerBlock.withLine(partyLine, textWidth(partyLine));
        }
        String cacheLine = cacheLine(rows);
        if (cacheLine != null) {
            headerBlock = headerBlock.withLine(cacheLine, textWidth(cacheLine));
        }
        TextBlock footerBlock = createTextBlock(this.renderHeaderFooter ? this.footer : null);
        int headerHeight = headerBlock.height(fontHeight);
        int footerHeight = footerBlock.height(fontHeight);
        int footerSpacing = footerBlock.hasLines() ? 1 : 0;

        int startingY = baseY + headerHeight + (headerBlock.hasLines() ? 1 : 0);

        String objectiveName = "";
        if (scoreObjectiveIn != null) {
            objectiveName = WordUtils.capitalize(scoreObjectiveIn.getDisplayName().replace("_", ""));
        }
        int objectiveLabelWidth = objectiveName.isEmpty() ? 0 : 5 + this.mc.fontRendererObj.getStringWidth(objectiveName);
        if (scoreObjectiveIn != null && scoreObjectiveIn.getRenderType() == IScoreObjectiveCriteria.EnumRenderType.HEARTS) {
            // Health is drawn inside the objective column, which needs the room for it
            objectiveLabelWidth = Math.max(objectiveLabelWidth, 5 + this.mc.fontRendererObj.getStringWidth("20.0hp"));
        }

        int nameColumnWidth = nameColumnWidth(rows);
        List<StatColumn> statColumns = buildStatColumns(columns, rows);
        int width = headSize + 2 + nameColumnWidth + 4;
        for (StatColumn column : statColumns) {
            width += column.width;
        }

        width = Math.max(width, Math.max(headerBlock.getMaxWidth(), footerBlock.getMaxWidth()));
        int totalContentWidth = width + objectiveLabelWidth;

        /*
         * Too wide for the screen - many columns at a large GUI scale - and the edges would be cut
         * off. Then the whole list is drawn smaller, and everything below is laid out on a screen
         * that is as much larger, so it fills the real one.
         */
        int fullWidth = totalContentWidth + 2 * this.backgroundBorderSize;
        float scale = fullWidth > scaledRes.getScaledWidth() ? (float) scaledRes.getScaledWidth() / fullWidth : 1.0F;
        int screenWidth = Math.round(scaledRes.getScaledWidth() / scale);
        int screenHeight = Math.round(scaledRes.getScaledHeight() / scale);

        this.scroll.nextFrame(playerListSize, calculateMaxVisiblePlayers(screenHeight, startingY, footerHeight, footerSpacing));
        // How many rows the list has room for; the background and the arrows go by this
        int visiblePlayerCount = this.scroll.end() - this.scroll.first();
        List<Row> drawnRows = rows.subList(this.scroll.first(), this.scroll.drawnEnd());

        GlStateManager.pushMatrix();
        GlStateManager.scale(scale, scale, 1.0F);

        int leftBound = screenWidth / 2 - totalContentWidth / 2;
        int startingX = leftBound + objectiveLabelWidth;
        int contentRight = startingX + width;

        int textBaselineOffset = this.entryHeight / 2 - 4;
        int playerSectionHeight = (visiblePlayerCount + 1) * (this.entryHeight + 1);
        drawRect(
                leftBound - this.backgroundBorderSize,
                baseY - this.backgroundBorderSize,
                leftBound + totalContentWidth + this.backgroundBorderSize,
                startingY + playerSectionHeight - 1 + footerSpacing + footerHeight + this.backgroundBorderSize,
                Integer.MIN_VALUE
        );

        drawRect(startingX, startingY, contentRight, startingY + this.entryHeight, ROW_COLOR);

        int contentCenterX = startingX + Math.round(width / 2.0f);
        drawCenteredLines(headerBlock, baseY, contentCenterX, fontHeight, textColor);

        int nameColumnStartX = startingX + headSize + 2;
        this.mc.fontRendererObj.drawStringWithShadow(NAME_HEADER, nameColumnStartX, startingY + textBaselineOffset, textColor);
        this.mc.fontRendererObj.drawStringWithShadow(objectiveName, startingX - objectiveLabelWidth, startingY + textBaselineOffset, textColor);

        int statColumnStartX = nameColumnStartX + nameColumnWidth;
        drawStatHeaders(statColumns, statColumnStartX, startingY + textBaselineOffset, textColor);

        int headerBottomY = startingY + this.entryHeight + 1;
        int listBottomY = headerBottomY + visiblePlayerCount * (this.entryHeight + 1) - 1;
        int ySpacer = headerBottomY - (int)(this.scroll.fraction() * (this.entryHeight + 1));

        /*
         * Rows are drawn only between the header and the end of the list: the top one slides under
         * the header, the extra one at the bottom must not spill into the footer. The scissor box
         * is in real pixels, counted from the bottom of the window, so the scale the list is drawn
         * at applies here by hand.
         */
        float pixelsPerUnit = scale * scaledRes.getScaleFactor();
        int clipTop = Math.round(headerBottomY * pixelsPerUnit);
        int clipBottom = Math.round(listBottomY * pixelsPerUnit);
        GL11.glEnable(GL11.GL_SCISSOR_TEST);
        GL11.glScissor(0, this.mc.displayHeight - clipBottom, this.mc.displayWidth, Math.max(0, clipBottom - clipTop));

        RowLayout layout = new RowLayout(leftBound, startingX, contentRight, statColumnStartX, textBaselineOffset, statColumns);
        for (Row row : drawnRows) {
            drawRow(row, layout, ySpacer, scoreObjectiveIn, textColor);
            ySpacer += this.entryHeight + 1;
        }

        GL11.glDisable(GL11.GL_SCISSOR_TEST);

        drawScrollArrows(contentRight - 10, headerBottomY, listBottomY, textColor);

        int footerY = startingY + playerSectionHeight + footerSpacing;
        drawCenteredLines(footerBlock, footerY, contentCenterX, fontHeight, textColor);

        GlStateManager.popMatrix();
    }

    /** One player: the skin, the name, the stats, and the objective in front of it all. */
    private void drawRow(Row row, RowLayout layout, int y, ScoreObjective objective, int textColor) {
        NetworkPlayerInfo playerInfo = row.info;
        boolean own = isSelf(playerInfo, this.mc.thePlayer.getGameProfile());
        drawRect(layout.left, y, layout.right, y + this.entryHeight, own ? OWN_ROW_COLOR : ROW_COLOR);

        GlStateManager.color(1.0F, 1.0F, 1.0F, 1.0F);
        GlStateManager.enableAlpha();
        GlStateManager.enableBlend();
        GlStateManager.tryBlendFuncSeparate(770, 771, 1, 0);

        drawHead(row, layout.left, y);

        int textY = y + layout.textOffset;
        /* Also without API stats: HP does not depend on them. A spectator has none at all. */
        drawPlayerStats(row.stats, layout.statColumns, layout.statsLeft, textY, textColor, row.lookup);
        boolean spectator = playerInfo.getGameType() == WorldSettings.GameType.SPECTATOR;
        this.mc.fontRendererObj.drawStringWithShadow(row.name, layout.left + headSize + 2, textY, spectator ? SPECTATOR_COLOR : -1);

        /* Chat-revealed players are not on the scoreboard, so there is nothing to draw for them. */
        if (objective != null && row.chatRow == null && !spectator) {
            this.drawScoreboardValues(objective, y, playerInfo.getGameProfile().getName(), layout.objectiveLeft, layout.left - 5, playerInfo);
        }
    }

    /** The face of the player's skin, or nothing when there is no skin to show. */
    private void drawHead(Row row, int x, int y) {
        NetworkPlayerInfo playerInfo = row.info;
        /* A nicked player's UUID is a local placeholder, so no skin can be loaded for it. */
        boolean hasSkin = row.chatRow == null || row.chatRow.hasRealProfile();
        if (!hasSkin || !(this.mc.isIntegratedServerRunning() || this.mc.getNetHandler().getNetworkManager().getIsencrypted())
                || playerInfo.getLocationSkin() == null) {
            return;
        }

        GameProfile gameProfile = playerInfo.getGameProfile();
        EntityPlayer entityPlayer = this.mc.theWorld.getPlayerEntityByUUID(gameProfile.getId());
        boolean upsideDown = entityPlayer != null && entityPlayer.isWearing(EnumPlayerModelParts.CAPE) && ("Dinnerbone".equals(gameProfile.getName()) || "Grumm".equals(gameProfile.getName()));
        this.mc.getTextureManager().bindTexture(playerInfo.getLocationSkin());
        int u = 8 + (upsideDown ? 8 : 0);
        int v = 8 * (upsideDown ? -1 : 1);
        Gui.drawScaledCustomSizeModalRect(x, y, 8.0F, u, 8, v, headSize, headSize, 64.0F, 64.0F);

        if (entityPlayer != null && entityPlayer.isWearing(EnumPlayerModelParts.HAT)) {
            Gui.drawScaledCustomSizeModalRect(x, y, 40.0F, u, 8, v, headSize, headSize, 64.0F, 64.0F);
        }
    }

    /** An arrow at each end of the list that has more rows beyond it. */
    private void drawScrollArrows(int x, int listTop, int listBottom, int textColor) {
        if (this.scroll.first() > 0) {
            this.mc.fontRendererObj.drawStringWithShadow(ChatColor.WHITE + "▲", x, listTop + 1, textColor);
        }

        if (this.scroll.end() < this.scroll.rowCount()) {
            this.mc.fontRendererObj.drawStringWithShadow(ChatColor.WHITE + "▼", x, listBottom - 9, textColor);
        }
    }

    /**
     * As wide as the widest name in the list, so a lobby without long ranks or names does not
     * pay for them - but never wider than the longest rank and name together, nor narrower than
     * its header.
     */
    private int nameColumnWidth(List<Row> rows) {
        int widest = textWidth(NAME_HEADER);
        for (Row row : rows) {
            widest = Math.max(widest, textWidth(row.name));
        }

        return Math.min(widest, textWidth(MAX_RANK_SAMPLE)) + COLUMN_GAP;
    }

    /**
     * A spectator's name, italic like vanilla draws it. Without its colours: a colour code ends
     * the italics, and the row is drawn see-through anyway.
     */
    private String spectatorName(NetworkPlayerInfo playerInfo) {
        String stripped = ChatColor.stripColor(this.getPlayerName(playerInfo));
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

        String name = this.getPlayerName(playerInfo);
        if (hPlayer == null) {
            return name;
        }

        if (hPlayer.isNicked()) {
            return this.getHPlayerName(playerInfo, hPlayer);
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

    /**
     * Whether a tab entry is the client player. By UUID, and by name as well: when the client
     * player is nicked, the server may list them under an identity of its own.
     */
    private static boolean isSelf(NetworkPlayerInfo playerInfo, GameProfile self) {
        GameProfile profile = playerInfo.getGameProfile();
        if (profile == null || self == null) {
            return false;
        }

        if (profile.getId() != null && profile.getId().equals(self.getId())) {
            return true;
        }

        return profile.getName() != null && profile.getName().equalsIgnoreCase(self.getName());
    }

    /** Looks a row's player up once per frame. Spectators get no stats, only their name. */
    private Row resolveRow(NetworkPlayerInfo playerInfo, StatWorld statWorld, Map<UUID, ChatRevealedPlayer> chatRows, String gamemode, LiveColumns live) {
        GameProfile gameProfile = playerInfo.getGameProfile();
        ChatRevealedPlayer chatRow = chatRows.get(gameProfile.getId());
        if (playerInfo.getGameType() == WorldSettings.GameType.SPECTATOR) {
            return new Row(playerInfo, null, chatRow, Collections.<String, Stat>emptyMap(), spectatorName(playerInfo), LookupState.DONE);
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

        if (live.any()) {
            stats = withLiveStats(stats, playerInfo, hPlayer, chatRow, live);
        }

        return new Row(playerInfo, hPlayer, chatRow, stats, displayName(playerInfo, hPlayer, chatRow),
                lookupState(hPlayer, statWorld, gameProfile.getId()));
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
    private static LookupState lookupState(HPlayer hPlayer, StatWorld statWorld, UUID uuid) {
        if (hPlayer == null) {
            return statWorld != null && uuid != null && statWorld.isLoading(uuid) ? LookupState.LOADING : LookupState.DONE;
        }

        return !hPlayer.isNicked() && !hPlayer.hasGameData() ? LookupState.FAILED : LookupState.DONE;
    }

    /**
     * The API stats plus HP, PING and SEEN. A copy: the API map belongs to the cached player and
     * is shared by every frame.
     */
    private Map<String, Stat> withLiveStats(Map<String, Stat> apiStats, NetworkPlayerInfo playerInfo, HPlayer hPlayer, ChatRevealedPlayer chatRow, LiveColumns live) {
        // A chat-revealed player has no tab entry and no scoreboard line to read these from
        String health = live.hp && chatRow == null ? healthOf(playerInfo, live) : null;
        String ping = live.ping && chatRow == null ? pingOf(playerInfo, hPlayer) : null;
        String seen = live.seen ? seenOf(playerInfo.getGameProfile(), chatRow != null || live.preGame) : null;
        if (health == null && ping == null && seen == null) {
            return apiStats;
        }

        Map<String, Stat> stats = new HashMap<>(apiStats);
        if (health != null) {
            stats.put(StatColumnLayout.HP, new StatString(StatColumnLayout.HP, health));
        }
        if (ping != null) {
            stats.put(StatColumnLayout.PING, new StatString(StatColumnLayout.PING, ping));
        }
        if (seen != null) {
            stats.put(StatColumnLayout.SEEN, new StatString(StatColumnLayout.SEEN, seen));
        }
        return stats;
    }

    /**
     * The ping the server lists when it is a real one. Hypixel lists 1 for everyone in a game, so
     * then it is the player's usual ping from bordic.xyz instead, marked with a "~" since it is an
     * average of an earlier day rather than this moment. Null while nothing is known.
     */
    private static String pingOf(NetworkPlayerInfo playerInfo, HPlayer hPlayer) {
        int listed = playerInfo.getResponseTime();
        if (listed > 1) {
            return pingColor(listed) + Integer.toString(listed);
        }

        UUID uuid = playerInfo.getGameProfile().getId();
        /* Only real accounts: a nick's UUID belongs to nobody, so there is nothing to find for it. */
        if (uuid == null || uuid.version() != 4 || (hPlayer != null && hPlayer.isNicked())) {
            return null;
        }

        int usual = PingCache.get().lookup(uuid);
        if (usual <= 0) {
            return null;
        }

        return pingColor(usual) + "~" + usual;
    }

    /**
     * "×3" for a player who is in a game with the client player for the third time, standing out
     * from then on. Null for the first time, and for the client player, who is never counted but
     * may be drawn under a nick.
     */
    private String seenOf(GameProfile profile, boolean preGame) {
        int games = Encounters.get().gamesWith(profile.getId(), profile.getName(), preGame);
        if (games < 2 || SessionStats.isSelf(profile.getName())) {
            return null;
        }

        ChatColor color = games < 3 ? ChatColor.GRAY : games < 5 ? ChatColor.GOLD : ChatColor.RED;
        return color + "×" + games;
    }

    /** Whether the game is still to start, for everyone in the tab alike - however they got there. */
    private boolean inPreGameLobby() {
        LobbyParties parties = LobbyParties.get();
        parties.enterWorld(this.mc.theWorld);
        return parties.isWaiting();
    }

    /** Coloured roughly like the vanilla ping bars. */
    private static ChatColor pingColor(int ping) {
        return ping < 100 ? ChatColor.GREEN
                : ping < 150 ? ChatColor.DARK_GREEN
                : ping < 250 ? ChatColor.YELLOW
                : ping < 400 ? ChatColor.GOLD
                : ChatColor.RED;
    }

    /**
     * Health in hit points, coloured by how much is left. The scoreboard comes first: Hypixel keeps
     * everyone's health there, near or far - but only an objective titled like health counts, so a
     * mode that puts something else in the tab or under the name tags does not show up as HP. The
     * player entity is the fallback, and only knows players within render distance.
     */
    private String healthOf(NetworkPlayerInfo playerInfo, LiveColumns live) {
        GameProfile profile = playerInfo.getGameProfile();
        String name = profile.getName();
        EntityPlayer entity = this.mc.theWorld == null || profile.getId() == null
                ? null
                : this.mc.theWorld.getPlayerEntityByUUID(profile.getId());

        float max = entity != null && entity.getMaxHealth() > 0 ? entity.getMaxHealth() : 20.0F;
        float health;

        if (live.healthObjective != null && name != null
                && live.scoreboard.entityHasObjective(name, live.healthObjective)) {
            health = live.scoreboard.getValueFromObjective(name, live.healthObjective).getScorePoints();
        } else if (entity != null) {
            health = entity.getHealth() + entity.getAbsorptionAmount();
        } else {
            return null;
        }

        if (health <= 0) {
            return ChatColor.DARK_GRAY + "0";
        }

        float fraction = health / max;
        ChatColor color = fraction > 0.75F ? ChatColor.GREEN
                : fraction > 0.5F ? ChatColor.YELLOW
                : fraction > 0.25F ? ChatColor.GOLD
                : ChatColor.RED;
        return color + Integer.toString(MathHelper.ceiling_float_int(health));
    }


    /**
     * A note above the list when stats come from the bordic.xyz cache, saying how old the oldest
     * of them are - they can be a day behind, which matters. Null when none do.
     */
    private static String cacheLine(List<Row> rows) {
        long oldest = Long.MAX_VALUE;
        for (Row row : rows) {
            if (row.hPlayer != null && row.hPlayer.isFromCache()) {
                oldest = Math.min(oldest, row.hPlayer.getCachedAt());
            }
        }

        if (oldest == Long.MAX_VALUE) {
            return null;
        }

        return ChatColor.GRAY + "Stats from bordic.xyz: up to "
                + StatFormatting.age(System.currentTimeMillis() - oldest) + " old, no winstreaks";
    }

    /**
     * The count of full parties that joined the pre-game lobby, shown above the player list -
     * or null in modes without teams.
     */
    private String partyLine() {
        int teamSize = HypixelLocation.teamSize();
        if (teamSize < 2) {
            return null;
        }

        int count = LobbyParties.get().fullParties(teamSize, SessionStats::isSelf, System.currentTimeMillis());
        return ChatColor.GOLD + "Full parties: " + (count > 0 ? ChatColor.RED : ChatColor.WHITE) + count
                + ChatColor.DARK_GRAY + " (" + teamSize + " players each, since you joined)";
    }

    private TextBlock createTextBlock(IChatComponent component) {
        if (component == null) {
            return TextBlock.EMPTY;
        }

        String[] lines = StringUtils.splitPreserveAllTokens(component.getFormattedText(), '\n');
        if (lines == null || lines.length == 0) {
            return TextBlock.EMPTY;
        }

        int maxWidth = 0;
        for (String line : lines) {
            maxWidth = Math.max(maxWidth, this.mc.fontRendererObj.getStringWidth(line));
        }

        return new TextBlock(lines, maxWidth);
    }

    private void drawCenteredLines(TextBlock block, int startY, int centerX, int fontHeight, int color) {
        if (!block.hasLines()) {
            return;
        }

        for (String line : block.getLines()) {
            this.drawCenteredString(this.mc.fontRendererObj, line, centerX, startY, color);
            startY += fontHeight;
        }
    }

    /** Each column is as wide as its header or its widest value, whichever is wider. */
    private List<StatColumn> buildStatColumns(List<StatColumnLayout.Column> columns, List<Row> rows) {
        if (columns == null || columns.isEmpty()) {
            return Collections.emptyList();
        }

        List<StatColumn> statColumns = new ArrayList<>(columns.size());
        for (StatColumnLayout.Column column : columns) {
            String key = column.getKey();
            String label = ChatColor.BOLD + key;
            int widest = textWidth(label);
            for (Row row : rows) {
                Stat stat = row.stats.get(key);
                if (stat != null) {
                    widest = Math.max(widest, textWidth(StatFormatting.valueOf(stat)));
                }
            }
            statColumns.add(new StatColumn(key, label, widest));
        }

        return statColumns;
    }

    private void drawStatHeaders(List<StatColumn> columns, int startX, int y, int color) {
        int x = startX;
        for (StatColumn column : columns) {
            this.mc.fontRendererObj.drawStringWithShadow(column.label, column.centered(x, textWidth(column.label)), y, color);
            x += column.width;
        }
    }

    /**
     * Draws each stat centred under the column of the same name; a column the player has nothing
     * for stays empty. While the stats are still loading, or could not be loaded, the first empty
     * column says so instead.
     */
    private void drawPlayerStats(Map<String, Stat> stats, List<StatColumn> columns, int startX, int baselineY, int color, LookupState lookup) {
        String pending = lookup == LookupState.LOADING ? loadingDots()
                : lookup == LookupState.FAILED ? FAILED_MARK
                : null;
        // Placed by the width of all three dots, so they grow in place instead of wobbling
        int pendingWidth = lookup == LookupState.LOADING ? textWidth(LOADING_DOTS) : pending == null ? 0 : textWidth(pending);
        int x = startX;
        for (StatColumn column : columns) {
            Stat stat = stats.get(column.key);
            if (stat != null) {
                String value = StatFormatting.valueOf(stat);
                this.mc.fontRendererObj.drawStringWithShadow(value, column.centered(x, textWidth(value)), baselineY, color);
            } else if (pending != null) {
                this.mc.fontRendererObj.drawStringWithShadow(pending, column.centered(x, pendingWidth), baselineY, color);
                pending = null;
            }
            x += column.width;
        }
    }

    /** ".", "..", "..." in turn, so a row that is waiting for its stats looks alive. */
    private static String loadingDots() {
        int dots = 1 + (int) (Minecraft.getSystemTime() / LOADING_FRAME_MS % 3L);
        return LOADING_DOTS.substring(0, LOADING_DOTS.length() - 3 + dots);
    }

    private int textWidth(String text) {
        Integer cached = this.textWidths.get(text);
        if (cached != null) {
            return cached;
        }

        if (this.textWidths.size() >= MAX_CACHED_WIDTHS) {
            this.textWidths.clear();
        }

        int width = this.mc.fontRendererObj.getStringWidth(text);
        this.textWidths.put(text, width);
        return width;
    }

    /**
     * Appends a row for every player that is only known from chat. A pre-game lobby hides who is
     * in it, so a name written in chat is the only thing that puts that player on the list - which
     * is the point: their stats are visible while leaving the lobby is still an option.
     *
     * @return the appended rows keyed by UUID, so the draw loop can tell them apart from real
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
    private String formatChatRevealedName(HPlayer hPlayer, ChatRevealedPlayer row) {
        if (!row.hasRealProfile()) {
            /* Nobody owns that name, so there are no stats to wait for either. */
            return HPlayer.NICK_TAG + ChatColor.WHITE + row.getName();
        }

        if (hPlayer == null) {
            /* Stats are still on their way in. */
            return ChatColor.GRAY + row.getName();
        }

        return hPlayer.getRankedName(row.getName());
    }

    /**
     * Sorts each team by a stat, highest first; the teams themselves keep their order, and so do
     * the spectators at the end. Whoever shows no number for it - still loading, a nick, a "-" -
     * goes to the bottom of their team, in the order they had. Chat-revealed players have no team,
     * so they are sorted in with the others that have none, as in a pre-game lobby.
     */
    private static void sortWithinTeams(List<Row> rows, final String sortKey) {
        final Map<String, Integer> teamOrder = new HashMap<>();
        for (Row row : rows) {
            String team = teamOf(row);
            if (!teamOrder.containsKey(team)) {
                teamOrder.put(team, teamOrder.size());
            }
        }

        // Stable, so equal values keep the name order they came in
        Collections.sort(rows, new Comparator<Row>() {
            @Override
            public int compare(Row a, Row b) {
                int byTeam = Integer.compare(teamOrder.get(teamOf(a)), teamOrder.get(teamOf(b)));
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
    private static String teamOf(Row row) {
        if (row.info.getGameType() == WorldSettings.GameType.SPECTATOR) {
            // Cannot clash with a team name: those never hold a control character
            return "\u0000spectators";
        }

        ScorePlayerTeam team = row.info.getPlayerTeam();
        return team == null ? "" : team.getRegisteredName();
    }

    /**
     * The server-listed players the tab draws a row for, sorted by team as the tab sorts them
     * before any stat sorting. Chat-revealed players are not part of it. Call on the client thread.
     */
    public List<NetworkPlayerInfo> listedPlayers() {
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
        return filtered;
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

        String strippedName = ChatColor.stripColor(this.getPlayerName(playerInfo));
        if (strippedName != null && strippedName.trim().startsWith("[NPC]")) {
            return false;
        }

        return PlayerNames.isValid(profile.getName());
    }

    private void drawScoreboardValues(ScoreObjective objectiveIn, int y, String playerName, int startX, int endX, NetworkPlayerInfo playerInfo) {
        int i = objectiveIn.getScoreboard().getValueFromObjective(playerName, objectiveIn).getScorePoints();

        if (objectiveIn.getRenderType() == IScoreObjectiveCriteria.EnumRenderType.HEARTS) {
            this.mc.getTextureManager().bindTexture(icons);

            if (this.lastTimeOpened == playerInfo.func_178855_p()) {
                if (i < playerInfo.func_178835_l()) {
                    playerInfo.func_178846_a(Minecraft.getSystemTime());
                    playerInfo.func_178844_b((long)(this.guiIngame.getUpdateCounter() + 20));
                } else if (i > playerInfo.func_178835_l()) {
                    playerInfo.func_178846_a(Minecraft.getSystemTime());
                    playerInfo.func_178844_b((long)(this.guiIngame.getUpdateCounter() + 10));
                }
            }

            if (Minecraft.getSystemTime() - playerInfo.func_178847_n() > 1000L || this.lastTimeOpened != playerInfo.func_178855_p()) {
                playerInfo.func_178836_b(i);
                playerInfo.func_178857_c(i);
                playerInfo.func_178846_a(Minecraft.getSystemTime());
            }

            playerInfo.func_178843_c(this.lastTimeOpened);
            playerInfo.func_178836_b(i);
            int j = MathHelper.ceiling_float_int((float)Math.max(i, playerInfo.func_178860_m()) / 2.0F);
            int k = Math.max(MathHelper.ceiling_float_int((float)(i / 2)), Math.max(MathHelper.ceiling_float_int((float)(playerInfo.func_178860_m() / 2)), 10));
            boolean flag = playerInfo.func_178858_o() > (long)this.guiIngame.getUpdateCounter() && (playerInfo.func_178858_o() - (long)this.guiIngame.getUpdateCounter()) / 3L % 2L == 1L;
            // Centred in the row like the text beside them: a heart is 9 high, a row 12
            float heartY = y + (this.entryHeight - HEART_SIZE) / 2;
            // Where the text of every other column sits, for when there is no room for hearts
            float textY = y + (this.entryHeight / 2 - 4);

            if (j > 0) {
                float f = Math.min((float)(endX - startX - 4) / (float)k, 9.0F);

                if (f > 3.0F) {
                    for (int l = j; l < k; ++l) {
                        this.drawTexturedModalRect((float)startX + (float)l * f, heartY, flag ? 25 : 16, 0, 9, 9);
                    }

                    for (int j1 = 0; j1 < j; ++j1) {
                        this.drawTexturedModalRect((float)startX + (float)j1 * f, heartY, flag ? 25 : 16, 0, 9, 9);

                        if (flag) {
                            if (j1 * 2 + 1 < playerInfo.func_178860_m()) {
                                this.drawTexturedModalRect((float)startX + (float)j1 * f, heartY, 70, 0, 9, 9);
                            }

                            if (j1 * 2 + 1 == playerInfo.func_178860_m()) {
                                this.drawTexturedModalRect((float)startX + (float)j1 * f, heartY, 79, 0, 9, 9);
                            }
                        }

                        if (j1 * 2 + 1 < i) {
                            this.drawTexturedModalRect((float)startX + (float)j1 * f, heartY, j1 >= 10 ? 160 : 52, 0, 9, 9);
                        }

                        if (j1 * 2 + 1 == i) {
                            this.drawTexturedModalRect((float)startX + (float)j1 * f, heartY, j1 >= 10 ? 169 : 61, 0, 9, 9);
                        }
                    }
                } else {
                    float f1 = MathHelper.clamp_float((float)i / 20.0F, 0.0F, 1.0F);
                    String s = "" + (float)i / 2.0F;

                    if (endX - this.mc.fontRendererObj.getStringWidth(s + "hp") >= startX) {
                        s = s + "hp";
                    }

                    this.mc.fontRendererObj.drawStringWithShadow(
                            s,
                            (float)((endX + startX) / 2 - this.mc.fontRendererObj.getStringWidth(s) / 2),
                            textY,
                            (int)((1.0F - f1) * 255.0F) << 16 | (int)(f1 * 255.0F) << 8
                    );
                }
            }
        } else {
            /* This is where Hypixel usually has Client draw Scoreboard Stats */

            String s1 = EnumChatFormatting.YELLOW + "" + i;
            this.mc.fontRendererObj.drawStringWithShadow(s1, (float)(endX - this.mc.fontRendererObj.getStringWidth(s1)), (float)y + (this.entryHeight / 2 - 4), 16777215);
        }
    }

    private static final class TextBlock {
        private static final TextBlock EMPTY = new TextBlock(new String[0], 0);
        private final String[] lines;
        private final int maxWidth;

        private TextBlock(String[] lines, int maxWidth) {
            this.lines = lines;
            this.maxWidth = maxWidth;
        }

        private boolean hasLines() {
            return this.lines.length > 0;
        }

        private int height(int lineHeight) {
            return this.lines.length * lineHeight;
        }

        private int getMaxWidth() {
            return this.maxWidth;
        }

        private String[] getLines() {
            return this.lines;
        }

        /** The same block with one more line at the bottom. */
        private TextBlock withLine(String line, int width) {
            String[] extended = java.util.Arrays.copyOf(this.lines, this.lines.length + 1);
            extended[this.lines.length] = line;
            return new TextBlock(extended, Math.max(this.maxWidth, width));
        }
    }

    private static final class StatColumn {
        private final String key;
        private final String label;
        /** The widest text in the column: its header or a value. */
        private final int contentWidth;
        /** What the column takes up, the gap to the next one included. */
        private final int width;

        private StatColumn(String key, String label, int contentWidth) {
            this.key = key;
            this.label = label;
            this.contentWidth = contentWidth;
            this.width = contentWidth + COLUMN_GAP;
        }

        /** Where text of that width starts to sit centred in a column that starts at {@code x}. */
        private int centered(int x, int textWidth) {
            return x + (this.contentWidth - textWidth) / 2;
        }
    }

    /** Which live columns this frame draws, and where health is read from. Worked out once per frame. */
    private static final class LiveColumns {
        /** Display slots that can hold everyone's health: the tab list, then under the name tags. */
        private static final int[] HEALTH_SLOTS = {0, 2};

        private final boolean hp;
        private final boolean ping;
        private final boolean seen;
        /** Whether the game is still to start, which {@code SEEN} counts in already. */
        private final boolean preGame;
        private final Scoreboard scoreboard;
        private final ScoreObjective healthObjective;

        private LiveColumns(boolean hp, boolean ping, boolean seen, boolean preGame, Scoreboard scoreboard,
                            ScoreObjective healthObjective) {
            this.hp = hp;
            this.ping = ping;
            this.seen = seen;
            this.preGame = preGame;
            this.scoreboard = scoreboard;
            this.healthObjective = healthObjective;
        }

        private boolean any() {
            return this.hp || this.ping || this.seen;
        }

        private static LiveColumns of(List<StatColumnLayout.Column> columns, boolean preGame, Scoreboard scoreboard) {
            boolean hp = false;
            boolean ping = false;
            boolean seen = false;
            if (columns != null) {
                for (StatColumnLayout.Column column : columns) {
                    hp |= StatColumnLayout.HP.equals(column.getKey());
                    ping |= StatColumnLayout.PING.equals(column.getKey());
                    seen |= StatColumnLayout.SEEN.equals(column.getKey());
                }
            }

            return new LiveColumns(hp, ping, seen, preGame, scoreboard, hp ? healthObjective(scoreboard) : null);
        }

        /** The first displayed objective titled like health, or null when none is. */
        private static ScoreObjective healthObjective(Scoreboard scoreboard) {
            if (scoreboard == null) {
                return null;
            }

            for (int slot : HEALTH_SLOTS) {
                ScoreObjective objective = scoreboard.getObjectiveInDisplaySlot(slot);
                if (objective != null && HealthLabels.isHealth(objective.getDisplayName(),
                        objective.getRenderType() == IScoreObjectiveCriteria.EnumRenderType.HEARTS)) {
                    return objective;
                }
            }

            return null;
        }
    }

    /** One tab entry with everything the draw loop needs to know about it. */
    private static final class Row {
        private final NetworkPlayerInfo info;
        private final HPlayer hPlayer;
        private final ChatRevealedPlayer chatRow;
        private final Map<String, Stat> stats;
        /** What the name column shows, formatting included. */
        private final String name;
        /** Whether the player's stats are still loading, or could not be loaded. */
        private final LookupState lookup;

        private Row(NetworkPlayerInfo info, HPlayer hPlayer, ChatRevealedPlayer chatRow, Map<String, Stat> stats, String name, LookupState lookup) {
            this.info = info;
            this.hPlayer = hPlayer;
            this.chatRow = chatRow;
            this.stats = stats;
            this.name = name;
            this.lookup = lookup;
        }
    }

    /** Where the parts of a row go, the same for every row of a frame. */
    private static final class RowLayout {
        /** The objective column comes first, left of the row's background. */
        private final int objectiveLeft;
        private final int left;
        private final int right;
        private final int statsLeft;
        /** From the top of a row down to its text. */
        private final int textOffset;
        private final List<StatColumn> statColumns;

        private RowLayout(int objectiveLeft, int left, int right, int statsLeft, int textOffset, List<StatColumn> statColumns) {
            this.objectiveLeft = objectiveLeft;
            this.left = left;
            this.right = right;
            this.statsLeft = statsLeft;
            this.textOffset = textOffset;
            this.statColumns = statColumns;
        }
    }

    /** Where a row's stats lookup stands: only loading and failed are drawn. */
    private enum LookupState {
        DONE,
        LOADING,
        FAILED
    }

    static class PlayerComparator implements Comparator<NetworkPlayerInfo> {
        private PlayerComparator() {
        }

        public int compare(NetworkPlayerInfo p_compare_1_, NetworkPlayerInfo p_compare_2_) {
            ScorePlayerTeam scoreplayerteam = p_compare_1_.getPlayerTeam();
            ScorePlayerTeam scoreplayerteam1 = p_compare_2_.getPlayerTeam();
            return ComparisonChain.start().compareTrueFirst(p_compare_1_.getGameType() != WorldSettings.GameType.SPECTATOR, p_compare_2_.getGameType() != WorldSettings.GameType.SPECTATOR).compare(scoreplayerteam != null ? scoreplayerteam.getRegisteredName() : "", scoreplayerteam1 != null ? scoreplayerteam1.getRegisteredName() : "").compare(p_compare_1_.getGameProfile().getName(), p_compare_2_.getGameProfile().getName()).result();
        }
    }

    /* Name of a nicked player: the tag stays white, but the nick itself keeps the team color so teams stay readable. */
    private String getHPlayerName(NetworkPlayerInfo playerInfo, HPlayer hPlayer) {
        ScorePlayerTeam team = playerInfo.getPlayerTeam();
        String teamPrefix = team != null ? team.getColorPrefix() : "";
        String teamSuffix = team != null ? team.getColorSuffix() : "";
        String nameColor = teamPrefix.isEmpty() ? ChatColor.WHITE.toString() : teamPrefix;
        return HPlayer.NICK_TAG + nameColor + playerInfo.getGameProfile().getName() + teamSuffix;
    }

    /**
     * Entry point used by vanilla GuiIngame. This object replaces the vanilla
     * GuiPlayerTabOverlay, so this override is what draws the stats tab list. Falls back to the
     * vanilla list whenever the mod is disabled.
     */
    @Override
    public void renderPlayerlist(int width, Scoreboard scoreboardIn, ScoreObjective scoreObjectiveIn) {
        TabStats tabStats = TabStats.getTabStats();
        GameOverlayListener listener = tabStats == null ? null : tabStats.getGameOverlayListener();

        if (listener == null || !listener.renderTab(scoreboardIn, scoreObjectiveIn)) {
            super.renderPlayerlist(width, scoreboardIn, scoreObjectiveIn);
        }
    }
}
