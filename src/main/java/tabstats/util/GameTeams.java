package tabstats.util;

import net.minecraft.client.Minecraft;
import net.minecraft.client.network.NetworkPlayerInfo;
import net.minecraft.scoreboard.ScorePlayerTeam;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** The Bed Wars teams: what they are called, and who plays for which as the tab list has it. */
public final class GameTeams {
    private static final Pattern TEAM_LETTER = Pattern.compile("[A-Z]");
    /** "BED DESTRUCTION > Blue Bed was ... by Klaus!". Players' own lines open with their name. */
    private static final Pattern DESTROYED_BED = Pattern.compile("^BED DESTRUCTION > (\\w+) Bed\\b");

    /** Colour code to team name, for the colours Hypixel gives its teams. */
    private static final Map<Character, String> TEAM_NAMES = new LinkedHashMap<>();
    /** Every word a team can be asked for by, lower-case, to its name. */
    private static final Map<String, String> TEAM_WORDS = new LinkedHashMap<>();

    static {
        team('c', "Red");
        team('9', "Blue");
        team('a', "Green");
        team('e', "Yellow");
        team('b', "Aqua");
        team('f', "White");
        team('d', "Pink");
        /* Which grey the Gray team is drawn in is not certain, so both count. */
        team('8', "Gray");
        team('7', "Gray");
        team('6', "Orange");
        team('2', "DarkGreen");
        team('5', "Purple");
        team('1', "DarkBlue");
        team('3', "Cyan");
        team('4', "DarkRed");
        team('0', "Black");
        TEAM_WORDS.put("grey", "Gray");
    }

    private static void team(char code, String name) {
        TEAM_NAMES.put(code, name);
        TEAM_WORDS.put(name.toLowerCase(Locale.ROOT), name);
    }

    private GameTeams() {
    }

    /**
     * The player's own team, or null when they have none, as in a pre-game lobby. A nicked player may
     * not be listed under their real UUID, so failing that by name. Client thread only, in a world.
     */
    public static String ownTeam(Minecraft mc) {
        return teamOf(ownEntry(mc));
    }

    /** The player's own tab entry, or null when none of theirs has a team. Client thread only, in a world. */
    public static NetworkPlayerInfo ownEntry(Minecraft mc) {
        NetworkPlayerInfo own = mc.thePlayer.sendQueue.getPlayerInfo(mc.thePlayer.getUniqueID());
        if (teamOf(own) != null) {
            return own;
        }

        for (NetworkPlayerInfo info : mc.thePlayer.sendQueue.getPlayerInfoMap()) {
            if (SessionStats.isSelf(info.getGameProfile()) && teamOf(info) != null) {
                return info;
            }
        }
        return null;
    }

    /** Whether the tab lists anyone in a team: a game does, its pre-game lobby does not. Client thread only, in a world. */
    public static boolean areShown(Minecraft mc) {
        for (NetworkPlayerInfo info : mc.thePlayer.sendQueue.getPlayerInfoMap()) {
            if (teamOf(info) != null) {
                return true;
            }
        }
        return false;
    }

    /** The team a player is listed under in the tab, or null when they have none. Client thread only, in a world. */
    public static String teamOf(Minecraft mc, UUID id) {
        return teamOf(mc.thePlayer.sendQueue.getPlayerInfo(id));
    }

    /**
     * What the tab list puts in front of the player's own name, or null when they are not listed. Not only
     * in Bed Wars, so without looking for a team. Client thread only, in a world.
     */
    public static String ownPrefix(Minecraft mc) {
        NetworkPlayerInfo own = mc.thePlayer.sendQueue.getPlayerInfo(mc.thePlayer.getUniqueID());
        if (own == null) {
            for (NetworkPlayerInfo info : mc.thePlayer.sendQueue.getPlayerInfoMap()) {
                if (SessionStats.isSelf(info.getGameProfile())) {
                    own = info;
                    break;
                }
            }
        }
        ScorePlayerTeam team = own == null ? null : own.getPlayerTeam();
        return team == null ? null : team.getColorPrefix();
    }

    /** The team of a tab entry, or null when it has none. */
    public static String teamOf(NetworkPlayerInfo info) {
        ScorePlayerTeam team = info == null ? null : info.getPlayerTeam();
        return fromPrefix(team == null ? null : team.getColorPrefix());
    }

    /** A team's name written in its own colour, for a line only the player sees. */
    public static String colored(String team) {
        return TEAM_NAMES.containsValue(team) ? "" + ChatColor.COLOR_CHAR + colorCode(team) + team : team;
    }

    /** The colour code of a team, white for a name that is no team. */
    public static char colorCode(String team) {
        for (Map.Entry<Character, String> entry : TEAM_NAMES.entrySet()) {
            if (entry.getValue().equals(team)) {
                return entry.getKey();
            }
        }
        return 'f';
    }

    /**
     * The team a tab entry belongs to, read off its team prefix - or null when it has none.
     *
     * <p>In a game Hypixel prefixes each player with the bold initial of their team in the team
     * colour, {@code §c§lR §c}. Ranks are prefixes as well, {@code §b[MVP§c+§b] }, so only a prefix
     * that is a lone capital letter counts as a team; its first colour is the team colour.
     */
    public static String fromPrefix(String prefix) {
        if (prefix == null || prefix.isEmpty()) {
            return null;
        }

        String stripped = ChatColor.stripColor(prefix);
        if (stripped == null || !TEAM_LETTER.matcher(stripped.trim()).matches()) {
            return null;
        }

        for (int i = 0; i + 1 < prefix.length(); i++) {
            if (prefix.charAt(i) == ChatColor.COLOR_CHAR) {
                String name = TEAM_NAMES.get(Character.toLowerCase(prefix.charAt(i + 1)));
                if (name != null) {
                    return name;
                }
            }
        }

        return null;
    }

    /**
     * The team whose bed a chat line says was destroyed, or null when it says no such thing.
     *
     * @param ownTeam the player's own team, whose bed is called "Your Bed"
     */
    public static String ofDestroyedBed(String line, String ownTeam) {
        String text = ChatColor.stripColor(line);
        Matcher bed = DESTROYED_BED.matcher(text == null ? "" : text.trim());
        if (!bed.find()) {
            return null;
        }
        return bed.group(1).equals("Your") ? ownTeam : fromWord(bed.group(1));
    }

    /** The team a word asks for - "red", "Blue", "grey" - or null when it names no team. */
    public static String fromWord(String word) {
        return word == null ? null : TEAM_WORDS.get(word.trim().toLowerCase(Locale.ROOT));
    }

    /** Every team word, for tab completion. */
    public static List<String> words() {
        return Collections.unmodifiableList(new ArrayList<>(TEAM_WORDS.keySet()));
    }
}
