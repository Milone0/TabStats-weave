package tabstats.render;

import com.mojang.authlib.GameProfile;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.scoreboard.IScoreObjectiveCriteria;
import net.minecraft.scoreboard.ScoreObjective;
import net.minecraft.scoreboard.Scoreboard;
import net.minecraft.util.MathHelper;
import net.minecraft.world.World;
import tabstats.config.StatColumnLayout;
import tabstats.playerapi.ChatRevealedPlayer;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.PingCache;
import tabstats.playerapi.api.stats.Stat;
import tabstats.playerapi.api.stats.StatString;
import tabstats.util.ChatColor;
import tabstats.util.Encounters;
import tabstats.util.HealthLabels;
import tabstats.util.SessionStats;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * The live columns HP, PING and SEEN, which come from the game rather than from the stats API. One
 * of these is made per frame: which of the columns it draws, and where health is read from.
 */
final class LiveStats {
    /** Display slots that can hold everyone's health: the tab list, then under the name tags. */
    private static final int[] HEALTH_SLOTS = {0, 2};

    private final boolean hp;
    private final boolean ping;
    private final boolean seen;
    /** Whether the game is still to start, which {@code SEEN} counts in already. */
    private final boolean preGame;
    private final World world;
    private final Scoreboard scoreboard;
    private final ScoreObjective healthObjective;

    LiveStats(boolean hp, boolean ping, boolean seen, boolean preGame, World world,
                      Scoreboard scoreboard, ScoreObjective healthObjective) {
        this.hp = hp;
        this.ping = ping;
        this.seen = seen;
        this.preGame = preGame;
        this.world = world;
        this.scoreboard = scoreboard;
        this.healthObjective = healthObjective;
    }

    static LiveStats of(List<StatColumnLayout.Column> columns, boolean preGame, World world) {
        Scoreboard scoreboard = world == null ? null : world.getScoreboard();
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

        return new LiveStats(hp, ping, seen, preGame, world, scoreboard, hp ? healthObjective(scoreboard) : null);
    }

    /**
     * The columns to draw. Nobody can lose health before the game starts, so until then there is no {@code HP}:
     * it would say 20 for everyone.
     */
    static List<StatColumnLayout.Column> shown(List<StatColumnLayout.Column> columns, boolean preGame) {
        if (columns == null || !preGame) {
            return columns;
        }

        List<StatColumnLayout.Column> shown = new ArrayList<>(columns);
        shown.removeIf(column -> StatColumnLayout.HP.equals(column.getKey()));
        return shown;
    }

    static boolean isHealth(ScoreObjective objective) {
        return objective != null && HealthLabels.isHealth(objective.getDisplayName(),
                objective.getRenderType() == IScoreObjectiveCriteria.EnumRenderType.HEARTS);
    }

    /** The first displayed objective titled like health, or null when none is. */
    private static ScoreObjective healthObjective(Scoreboard scoreboard) {
        if (scoreboard == null) {
            return null;
        }

        for (int slot : HEALTH_SLOTS) {
            ScoreObjective objective = scoreboard.getObjectiveInDisplaySlot(slot);
            if (isHealth(objective)) {
                return objective;
            }
        }

        return null;
    }

    /**
     * The API stats plus HP, PING and SEEN. A copy: the API map belongs to the cached player and
     * is shared by every frame.
     */
    Map<String, Stat> addTo(Map<String, Stat> apiStats, NetworkPlayerInfo playerInfo, HPlayer hPlayer, ChatRevealedPlayer chatRow) {
        if (!this.hp && !this.ping && !this.seen) {
            return apiStats;
        }

        // The made-up entry of a chat-revealed player lists no ping, but their account is known, so the usual one is too
        boolean nicked = chatRow != null && !chatRow.hasRealProfile() || hPlayer != null && hPlayer.isNicked();
        String health = this.hp && chatRow == null ? healthOf(playerInfo) : null;
        String ping = this.ping ? pingOf(playerInfo, nicked) : null;
        String seen = this.seen ? seenOf(playerInfo.getGameProfile(), chatRow != null || this.preGame) : null;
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
    private static String pingOf(NetworkPlayerInfo playerInfo, boolean nicked) {
        int listed = playerInfo.getResponseTime();
        if (listed > 1) {
            return pingColor(listed) + Integer.toString(listed);
        }

        UUID uuid = playerInfo.getGameProfile().getId();
        /* Only real accounts: a nick's UUID belongs to nobody, so there is nothing to find for it. */
        if (uuid == null || uuid.version() != 4 || nicked) {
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
    private static String seenOf(GameProfile profile, boolean preGame) {
        int games = Encounters.get().gamesWith(profile.getId(), profile.getName(), preGame);
        return SessionStats.isSelf(profile.getName()) ? null : seenText(games);
    }

    static String seenText(int games) {
        if (games < 2) {
            return null;
        }

        ChatColor color = games < 3 ? ChatColor.GRAY : games < 5 ? ChatColor.GOLD : ChatColor.RED;
        return color + "×" + games;
    }

    /** Coloured roughly like the vanilla ping bars. */
    static ChatColor pingColor(int ping) {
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
     *
     * <p>A score of 0 counts as none: reading a score the server never sent creates it as 0, which
     * drawing the tab and the name tags does.
     */
    private String healthOf(NetworkPlayerInfo playerInfo) {
        GameProfile profile = playerInfo.getGameProfile();
        String name = profile.getName();
        EntityPlayer entity = this.world == null || profile.getId() == null
                ? null
                : this.world.getPlayerEntityByUUID(profile.getId());

        float max = entity != null && entity.getMaxHealth() > 0 ? entity.getMaxHealth() : 20.0F;
        float health = 0.0F;

        if (this.healthObjective != null && name != null
                && this.scoreboard.entityHasObjective(name, this.healthObjective)) {
            health = this.scoreboard.getValueFromObjective(name, this.healthObjective).getScorePoints();
        }
        if (health <= 0) {
            if (entity == null) {
                return null;
            }
            health = entity.getHealth() + entity.getAbsorptionAmount();
        }

        return healthText(health, max);
    }

    static String healthText(float health, float max) {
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
}
