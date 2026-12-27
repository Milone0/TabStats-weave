package tabstats.render;

import tabstats.TabStats;
import tabstats.config.StatColumnLayout;
import tabstats.listener.GameOverlayListener;
import tabstats.playerapi.api.stats.Stat;
import tabstats.render.TabRow.LookupState;
import tabstats.util.ChatColor;
import tabstats.util.GameState;
import tabstats.util.GameTeams;
import tabstats.util.HypixelLocation;
import tabstats.util.LobbyParties;
import tabstats.util.SessionStats;
import tabstats.util.StatFormatting;
import com.mojang.authlib.GameProfile;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Gui;
import net.minecraft.client.gui.GuiIngame;
import net.minecraft.client.gui.GuiPlayerTabOverlay;
import net.minecraft.client.gui.ScaledResolution;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.client.renderer.GlStateManager;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EnumPlayerModelParts;
import net.minecraft.scoreboard.IScoreObjectiveCriteria;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.EnumChatFormatting;
import net.minecraft.util.IChatComponent;
import net.minecraft.util.MathHelper;
import net.minecraft.world.WorldSettings;
import org.apache.commons.lang3.text.WordUtils;
import org.lwjgl.opengl.GL11;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/** Draws the tab list with the stats. Who is in it and what each row says comes from {@link TabRows}. */
public class StatsTab extends GuiPlayerTabOverlay {
    /** The widest the name column gets: the longest rank in front of the longest name. */
    private static final String MAX_RANK_SAMPLE = ChatColor.BOLD + "[YOUTUBE] WWWWWWWWWWWWWWWW";
    private static final String NAME_HEADER = ChatColor.BOLD + "NAME";
    /** See-through white, the colour vanilla draws spectators' names in. */
    private static final int SPECTATOR_COLOR = 0x90FFFFFF;
    /** The faint white behind each row, and behind the column headers. */
    private static final int ROW_COLOR = 0x20FFFFFF;
    /** Twice as strong, behind the client player's own row, so it is found at a glance. */
    private static final int OWN_ROW_COLOR = 0x40FFFFFF;
    /** How opaque the team colour lies over a teammate's row, and stronger over the client player's own. */
    private static final int TEAM_TINT_ALPHA = 0x40000000;
    private static final int OWN_TINT_ALPHA = 0x60000000;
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
    private final TabRows rows;
    /** Pixel widths of stat values. They hardly change between frames, and measuring is not free. */
    private final WrappedText headerText = new WrappedText();
    private final WrappedText footerText = new WrappedText();
    private final Map<String, Integer> textWidths = new HashMap<>();
    private static final int MAX_CACHED_WIDTHS = 4096;
    /** The vanilla copies of these are private, so the hearts animation keeps its own. */
    private boolean beingRendered;

    public StatsTab(Minecraft mcIn, GuiIngame guiIngameIn) {
        super(mcIn, guiIngameIn);
        this.mc = mcIn;
        this.guiIngame = guiIngameIn;
        this.rows = new TabRows(mcIn, this::getPlayerName);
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
            // The font may have changed since: another language, or a resource pack
            this.textWidths.clear();
            this.headerText.forget();
            this.footerText.forget();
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
     * The server-listed players the tab draws a row for, sorted by team as the tab sorts them
     * before any stat sorting. Chat-revealed players are not part of it. Call on the client thread.
     */
    public List<NetworkPlayerInfo> listedPlayers() {
        return this.rows.listedPlayers();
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
        boolean preGame = inPreGameLobby();
        columns = LiveStats.shown(columns, preGame);
        if (preGame && LiveStats.isHealth(scoreObjectiveIn)) {
            scoreObjectiveIn = null;
        }
        // Every row is there up front: the column widths, and the cache line, depend on all of them
        List<TabRow> rows = this.rows.collect(TabStats.getTabStats().getStatWorld(), gamemode,
                LiveStats.of(columns, preGame, this.mc.theWorld), sortKey);
        int playerListSize = rows.size();

        ScaledResolution scaledRes = new ScaledResolution(this.mc);
        int baseY = 20;
        int fontHeight = this.mc.fontRendererObj.FONT_HEIGHT;
        int textColor = ChatColor.WHITE.getRGB();

        // As wide as vanilla lets the header and footer get before it wraps them
        int maxLineWidth = scaledRes.getScaledWidth() - 50;
        TextBlock headerBlock = this.headerText.get(this.renderHeaderFooter ? this.header : null, maxLineWidth);
        String partyLine = preGame ? partyLine() : null;
        if (partyLine != null) {
            headerBlock = headerBlock.withLine(partyLine, textWidth(partyLine));
        }
        String cacheLine = cacheLine(rows);
        if (cacheLine != null) {
            headerBlock = headerBlock.withLine(cacheLine, textWidth(cacheLine));
        }
        TextBlock footerBlock = this.footerText.get(this.renderHeaderFooter ? this.footer : null, maxLineWidth);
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
        List<TabRow> drawnRows = rows.subList(this.scroll.first(), this.scroll.drawnEnd());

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

        String ownTeam = GameTeams.ownTeam(this.mc);
        int teamColor = ownTeam == null ? 0 : this.mc.fontRendererObj.getColorCode(GameTeams.colorCode(ownTeam)) & 0xFFFFFF;
        RowLayout layout = new RowLayout(leftBound, startingX, contentRight, statColumnStartX, textBaselineOffset, statColumns, ownTeam, teamColor);
        for (TabRow row : drawnRows) {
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
    private void drawRow(TabRow row, RowLayout layout, int y, ScoreObjective objective, int textColor) {
        NetworkPlayerInfo playerInfo = row.info;
        boolean own = SessionStats.isSelf(playerInfo.getGameProfile());
        drawRect(layout.left, y, layout.right, y + this.entryHeight, own ? OWN_ROW_COLOR : ROW_COLOR);
        // By the prefix, not row.team: that one puts teammates waiting to respawn with the spectators
        if (layout.ownTeam != null && (own || layout.ownTeam.equals(GameTeams.teamOf(playerInfo)))) {
            drawRect(layout.left, y, layout.right, y + this.entryHeight, (own ? OWN_TINT_ALPHA : TEAM_TINT_ALPHA) | layout.teamColor);
        }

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
    private void drawHead(TabRow row, int x, int y) {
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
    private int nameColumnWidth(List<TabRow> rows) {
        int widest = textWidth(NAME_HEADER);
        for (TabRow row : rows) {
            widest = Math.max(widest, textWidth(row.name));
        }

        return Math.min(widest, textWidth(MAX_RANK_SAMPLE)) + COLUMN_GAP;
    }

    /** Whether the game is still to start, for everyone in the tab alike - however they got there. */
    private boolean inPreGameLobby() {
        return GameState.get().getPhase() == GameState.Phase.LOBBY;
    }

    /**
     * A note above the list when stats come from the bordic.xyz cache, saying how old the oldest
     * of them are - they can be a day behind, which matters. Null when none do.
     */
    private static String cacheLine(List<TabRow> rows) {
        long oldest = Long.MAX_VALUE;
        for (TabRow row : rows) {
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

    /** The header or footer as last wrapped, which would otherwise be done again for every frame. */
    private final class WrappedText {
        private IChatComponent component;
        private int maxLineWidth;
        private TextBlock block;

        TextBlock get(IChatComponent component, int maxLineWidth) {
            // By identity: the server sends a new one for every change
            if (this.block == null || this.component != component || this.maxLineWidth != maxLineWidth) {
                this.component = component;
                this.maxLineWidth = maxLineWidth;
                this.block = createTextBlock(component, maxLineWidth);
            }
            return this.block;
        }

        void forget() {
            this.component = null;
            this.block = null;
        }
    }

    private TextBlock createTextBlock(IChatComponent component, int maxLineWidth) {
        if (component == null) {
            return TextBlock.EMPTY;
        }

        String[] lines = this.mc.fontRendererObj.listFormattedStringToWidth(component.getFormattedText(), maxLineWidth)
                .toArray(new String[0]);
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
    private List<StatColumn> buildStatColumns(List<StatColumnLayout.Column> columns, List<TabRow> rows) {
        if (columns == null || columns.isEmpty()) {
            return Collections.emptyList();
        }

        List<StatColumn> statColumns = new ArrayList<>(columns.size());
        for (StatColumnLayout.Column column : columns) {
            String key = column.getKey();
            String label = ChatColor.BOLD + key;
            int widest = textWidth(label);
            for (TabRow row : rows) {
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
        /** The client player's team, whose rows are tinted in its colour, or null for none. */
        private final String ownTeam;
        private final int teamColor;

        private RowLayout(int objectiveLeft, int left, int right, int statsLeft, int textOffset, List<StatColumn> statColumns,
                          String ownTeam, int teamColor) {
            this.objectiveLeft = objectiveLeft;
            this.left = left;
            this.right = right;
            this.statsLeft = statsLeft;
            this.textOffset = textOffset;
            this.statColumns = statColumns;
            this.ownTeam = ownTeam;
            this.teamColor = teamColor;
        }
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
