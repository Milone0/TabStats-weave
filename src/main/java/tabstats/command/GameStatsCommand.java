package tabstats.command;

import net.minecraft.client.Minecraft;
import net.minecraft.util.BlockPos;
import net.weavemc.api.command.Command;
import tabstats.config.ModConfig;
import tabstats.config.StatColumnLayout;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.PlayerLookup;
import tabstats.playerapi.api.games.HGameBase;
import tabstats.playerapi.api.games.bedwars.BedwarsUtil;
import tabstats.playerapi.api.stats.Stat;
import tabstats.playerapi.api.stats.StatString;
import tabstats.shout.Shouter;
import tabstats.util.GameTeams;
import tabstats.util.OwnChat;
import tabstats.util.ChatColor;
import tabstats.util.Gamemodes;
import tabstats.util.Handler;
import tabstats.util.HypixelServer;
import tabstats.util.PartyTracker;
import tabstats.util.SessionStats;
import tabstats.util.StatFormatting;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Supplier;

/**
 * Writes the stats of named players into the chat, for one gamemode.
 *
 * <p>One instance stands for one command: {@code /bw} is this class pointed at BEDWARS,
 * {@code /sw} at SKYWARS and {@code /duels} at DUELS. Which stats are shown,
 * and in which order, is whatever the mod is set to show in the tab list for that gamemode -
 * unless the command names stats of its own, which then win and appear in the order they were
 * typed, even if the tab list has them switched off.
 *
 * <pre>
 *   /bw Hans              every configured stat of Hans
 *   /bw Hans Klaus        the same for two players
 *   /bw Hans Klaus fkdr   only the FKDR of both
 *   /bw p fkdr            only the FKDR, for everyone in the party
 *   /bw session           what you did yourself since the game was started
 *   /bw session reset     starts that count from zero again
 *   /bw shout [...]       the tab list into the chat, for the team - see {@link Shouter}
 * </pre>
 *
 * "session" and "shout" exist for Bed Wars only.
 */
public class GameStatsCommand extends Command {
    /** A party can hold far more players than is worth spending API calls on in one go. */
    private static final int MAX_TARGETS = 20;

    private final String gamemode;
    private final String tag;

    /**
     * @param name the command name, without the slash
     * @param gamemode one of {@link StatColumnLayout#GAMEMODES}
     * @param tag the short label the chat output is prefixed with
     */
    public GameStatsCommand(String name, String gamemode, String tag, String... aliases) {
        super(name, aliases);
        this.gamemode = gamemode;
        this.tag = tag;
    }

    /**
     * Off Hypixel the command is left to the server, which may well have a {@code /bw} of its own -
     * neither run nor tab-completed here.
     */
    @Override
    public boolean matches(String message) {
        return HypixelServer.isOnHypixel() && super.matches(message);
    }

    /**
     * Weave passes the command name itself as args[0], so a bare "/bw" is length 1.
     */
    @Override
    public void execute(String[] args) {
        if (args.length > 1 && hasShout() && isShoutToken(args[1])) {
            Shouter.run(this.gamemode, Arrays.copyOfRange(args, 2, args.length), false, false);
            return;
        }

        if (args.length > 1 && hasSession() && "session".equalsIgnoreCase(args[1])) {
            runSession(String.join(" ", Arrays.copyOfRange(args, 2, args.length)).trim());
            return;
        }

        List<String> names = new ArrayList<>();
        List<String> statKeys = new ArrayList<>();
        Set<String> knownStats = knownStats();

        for (int i = 1; i < args.length; i++) {
            String token = args[i] == null ? "" : args[i].trim();
            if (token.isEmpty()) {
                continue;
            }

            String key = StatFormatting.key(token);
            /*
             * Names come first, stats after them: a token is read as a stat once at least one
             * name stands in front of it, and from the first stat on nothing but stats follows.
             */
            boolean readAsStat = !statKeys.isEmpty() || (!names.isEmpty() && knownStats.contains(key));
            if (!readAsStat) {
                names.add(token);
                continue;
            }

            if (!knownStats.contains(key)) {
                sendLines(singleLine(ChatColor.RED + "Unknown stat " + ChatColor.WHITE + token
                        + ChatColor.RED + ". Available: " + ChatColor.GRAY + join(knownStats)));
                return;
            }

            if (!statKeys.contains(key)) {
                statKeys.add(key);
            }
        }

        if (names.isEmpty()) {
            sendUsage();
            return;
        }

        if (!wantsParty(names)) {
            lookUp(dedupe(names), statKeys);
            return;
        }

        final List<String> requested = names;
        PartyTracker.request((members, error) -> {
            if (error != null) {
                sendLines(singleLine(ChatColor.RED + error));
                return;
            }

            List<String> expanded = new ArrayList<>();
            for (String name : requested) {
                if (isPartyToken(name)) {
                    expanded.addAll(members);
                } else {
                    expanded.add(name);
                }
            }

            List<String> targets = dedupe(expanded);
            if (targets.isEmpty()) {
                sendLines(singleLine(ChatColor.RED + "You are not in a party."));
                return;
            }

            lookUp(targets, statKeys);
        });
    }

    /** Offers the party shorthand and the stat names, so the stats do not have to be memorised. */
    @Override
    public String[] getSuggestions(String[] args, BlockPos targetPos) {
        if (args == null || args.length == 0) {
            return null;
        }

        String current = args[args.length - 1].toLowerCase(Locale.ROOT);
        List<String> suggestions = new ArrayList<>();

        if (args.length == 1) {
            if ("p".startsWith(current)) {
                suggestions.add("p");
            }
            if (hasSession() && "session".startsWith(current)) {
                suggestions.add("session");
            }
            if (hasShout() && "shout".startsWith(current)) {
                suggestions.add("shout");
            }
        } else if (args.length == 2 && hasSession() && "session".equalsIgnoreCase(args[0])) {
            if ("reset".startsWith(current)) {
                suggestions.add("reset");
            }
        } else if (hasShout() && isShoutToken(args[0])) {
            List<String> words = new ArrayList<>();
            words.add("all");
            words.addAll(GameTeams.words());
            for (String word : words) {
                if (word.startsWith(current)) {
                    suggestions.add(word);
                }
            }
        } else {
            for (String stat : knownStats()) {
                String lower = stat.toLowerCase(Locale.ROOT);
                if (lower.startsWith(current)) {
                    suggestions.add(lower);
                }
            }
        }

        return suggestions.isEmpty() ? null : suggestions.toArray(new String[0]);
    }

    /** Only Bed Wars games are counted. */
    private boolean hasSession() {
        return Gamemodes.BEDWARS.equals(this.gamemode);
    }

    /** What counts as good, and the teams, are set up for Bed Wars. */
    private boolean hasShout() {
        return Gamemodes.BEDWARS.equals(this.gamemode);
    }

    /** Anything unknown behind "session" is a typo, not the name of a player to look up. */
    private void runSession(String rest) {
        if (rest.isEmpty()) {
            printSession();
        } else if ("reset".equalsIgnoreCase(rest)) {
            Handler.onClientThread(() -> SessionStats.get().reset(System.currentTimeMillis()));
            sendLines(singleLine(ChatColor.GREEN + "Your session starts over."));
        } else {
            sendLines(singleLine(ChatColor.RED + "Usage: " + ChatColor.WHITE + "/" + getName() + " session [reset]"));
        }
    }

    private void printSession() {
        sendOnClientThread(() -> {
            long now = System.currentTimeMillis();
            SessionStats session = SessionStats.get();
            /* The game just left may not have been followed by a chat line yet. */
            session.enterWorld(Minecraft.getMinecraft().theWorld, now);

            double fkdr = HGameBase.ratio(session.getFinalKills(), session.getFinalDeaths());
            double wlr = HGameBase.ratio(session.getWins(), session.getLosses());
            double kdr = HGameBase.ratio(session.getKills(), session.getDeaths());
            double bblr = HGameBase.ratio(session.getBedsBroken(), session.getBedsLost());

            List<String> lines = singleLine(ChatColor.WHITE + "Your session" + ChatColor.DARK_GRAY
                    + " (" + session.duration(now) + ")");
            lines.add(sessionLine("Wins", session.getWins(), "Losses", session.getLosses(),
                    "WLR", BedwarsUtil.getWlrColor(wlr), wlr));
            lines.add(sessionLine("Kills", session.getKills(), "Deaths", session.getDeaths(),
                    "KDR", BedwarsUtil.getWlrColor(kdr), kdr));
            lines.add(sessionLine("Finals", session.getFinalKills(), "Final deaths", session.getFinalDeaths(),
                    "FKDR", BedwarsUtil.getFkdrColor(fkdr), fkdr));
            lines.add(sessionLine("Beds broken", session.getBedsBroken(), "Beds lost", session.getBedsLost(),
                    "BBLR", BedwarsUtil.getBblrColor(bblr), bblr));
            return lines;
        });
    }

    private static String sessionLine(String good, int goodCount, String bad, int badCount,
                                      String ratioName, ChatColor ratioColor, double ratio) {
        String separator = ChatColor.DARK_GRAY + " | ";
        return "  " + ChatColor.GRAY + good + " " + ChatColor.GREEN + goodCount
                + separator + ChatColor.GRAY + bad + " " + ChatColor.RED + badCount
                + separator + ChatColor.GRAY + ratioName + " " + ratioColor + ratio;
    }

    /**
     * Resolves every target at once and prints them in the order they were asked for, rather than
     * in the order the answers happen to come back.
     */
    private void lookUp(List<String> targets, List<String> statKeys) {
        List<String> limited = targets;
        if (targets.size() > MAX_TARGETS) {
            limited = new ArrayList<>(targets.subList(0, MAX_TARGETS));
            sendLines(singleLine(ChatColor.GRAY + "Only the first " + MAX_TARGETS + " players are looked up."));
        }

        final PlayerLookup.Result[] results = new PlayerLookup.Result[limited.size()];
        final AtomicInteger remaining = new AtomicInteger(limited.size());

        for (int i = 0; i < limited.size(); i++) {
            final int index = i;
            PlayerLookup.lookup(limited.get(i), result -> {
                results[index] = result;
                if (remaining.decrementAndGet() == 0) {
                    print(results, statKeys);
                }
            });
        }
    }

    /**
     * Builds and sends the lines on the client thread - reading the stats touches the column
     * layout, which the tab list is rendering from at the same time.
     */
    private void print(PlayerLookup.Result[] results, List<String> statKeys) {
        sendOnClientThread(() -> {
            List<String> lines = new ArrayList<>(results.length);
            for (PlayerLookup.Result result : results) {
                lines.add(line(result, statKeys));
            }
            return lines;
        });
    }

    private String line(PlayerLookup.Result result, List<String> statKeys) {
        String prefix = ChatColor.GOLD + "[" + this.tag + "] " + ChatColor.RESET;
        if (result == null) {
            return prefix + ChatColor.RED + "Lookup failed.";
        }

        if (!result.isOk()) {
            return prefix + ChatColor.WHITE + result.getName() + ChatColor.DARK_GRAY + " - "
                    + ChatColor.RED + reason(result.getStatus());
        }

        HPlayer player = result.getPlayer();
        List<Stat> stats = statKeys.isEmpty()
                ? StatFormatting.configuredStats(player, this.gamemode)
                : pick(player, statKeys);

        StringBuilder values = new StringBuilder();
        for (Stat stat : stats) {
            String value = StatFormatting.valueOf(stat);
            if (value == null || value.trim().isEmpty()) {
                /* A column the player has nothing for, such as an untagged player under TAG. */
                continue;
            }

            if (values.length() > 0) {
                values.append(ChatColor.DARK_GRAY).append(" | ");
            }

            values.append(ChatColor.GRAY).append(StatFormatting.key(stat.getStatName()))
                    .append(' ').append(value);
        }

        String name = player.getRankedName(result.getName());
        if (values.length() == 0) {
            return prefix + name + ChatColor.DARK_GRAY + " - " + ChatColor.RED + "no " + this.tag + " stats";
        }

        // Cached stats say how old they are: a day can matter for someone who plays a lot
        String age = player.isFromCache()
                ? ChatColor.DARK_GRAY + " (" + StatFormatting.age(System.currentTimeMillis() - player.getCachedAt()) + " old)"
                : "";
        return prefix + name + ChatColor.DARK_GRAY + " » " + values + age;
    }

    /** The stats the command named, in that order, whether or not the tab list shows them. */
    private List<Stat> pick(HPlayer player, List<String> statKeys) {
        List<Stat> available = StatFormatting.rawStats(player, this.gamemode);
        List<Stat> picked = new ArrayList<>(statKeys.size());

        for (String key : statKeys) {
            Stat stat = StatFormatting.find(available, key);
            String value = StatFormatting.valueOf(stat);
            /* A stat that was asked for by name is shown either way, empty or not. */
            picked.add(value.trim().isEmpty() ? new StatString(key, ChatColor.GRAY + "-") : stat);
        }

        return picked;
    }

    private String reason(PlayerLookup.Status status) {
        switch (status) {
            case UNKNOWN_NAME:
                return "no such player (nicked?)";
            case NO_HYPIXEL_DATA:
                return "never played on Hypixel";
            case NOT_CACHED:
                return "bordic.xyz has no stats for them - a Hypixel key (/tabstats -> Stats Source) looks anyone up";
            case RATE_LIMITED:
                return "Mojang is rate-limiting name lookups, try again in a minute";
            case COOLDOWN:
                return "Hypixel was just asked for this player, try again in a minute";
            default:
                return "lookup failed, try again";
        }
    }

    /**
     * Every stat of this gamemode, in the configured order, hidden ones included. The live
     * columns, like HP, are left out: they belong to the tab, not to a lookup.
     */
    private Set<String> knownStats() {
        Set<String> names = new LinkedHashSet<>();
        for (StatColumnLayout.Column column : ModConfig.getInstance().getStatColumns().getColumns(this.gamemode)) {
            if (!StatColumnLayout.isLive(column.getKey())) {
                names.add(column.getKey());
            }
        }
        return names;
    }

    private boolean wantsParty(List<String> names) {
        for (String name : names) {
            if (isPartyToken(name)) {
                return true;
            }
        }
        return false;
    }

    /**
     * "p" is shorter than any Minecraft name. "party" is not - a player of that name cannot be
     * looked up by it, which is the price of the longer spelling.
     */
    private boolean isPartyToken(String name) {
        return "p".equalsIgnoreCase(name) || "party".equalsIgnoreCase(name);
    }

    /** Like "party", "shout" is a word a player could be named - the price of a readable command. */
    private boolean isShoutToken(String token) {
        return "shout".equalsIgnoreCase(token);
    }

    private List<String> dedupe(List<String> names) {
        List<String> unique = new ArrayList<>(names.size());
        for (String name : names) {
            boolean seen = false;
            for (String candidate : unique) {
                if (candidate.equalsIgnoreCase(name)) {
                    seen = true;
                    break;
                }
            }

            if (!seen) {
                unique.add(name);
            }
        }

        return unique;
    }

    private void sendUsage() {
        List<String> lines = new ArrayList<>();
        String name = "/" + getName();
        lines.add(ChatColor.GOLD + "[" + this.tag + "] " + ChatColor.GRAY + "Usage:");
        lines.add(ChatColor.GRAY + "  " + name + " <player> [player ...] [stat ...]");
        lines.add(ChatColor.GRAY + "  " + name + " p" + ChatColor.DARK_GRAY + " - everyone in your party");
        if (hasSession()) {
            lines.add(ChatColor.GRAY + "  " + name + " session [reset]" + ChatColor.DARK_GRAY + " - your own stats since you started Minecraft");
        }
        if (hasShout()) {
            lines.add(ChatColor.GRAY + "  " + name + " shout [all | <team> ... | <player> ...]"
                    + ChatColor.DARK_GRAY + " - the tab list into your chat");
            lines.add(ChatColor.GRAY + "  /shout " + name + " shout ..." + ChatColor.DARK_GRAY + " - the same, to everyone");
        }
        lines.add(ChatColor.GRAY + "  Stats: " + ChatColor.DARK_GRAY + join(knownStats()));
        sendLines(lines);
    }

    private List<String> singleLine(String line) {
        List<String> lines = new ArrayList<>(1);
        lines.add(ChatColor.GOLD + "[" + this.tag + "] " + ChatColor.RESET + line);
        return lines;
    }

    private static String join(Set<String> values) {
        StringBuilder builder = new StringBuilder();
        for (String value : values) {
            if (builder.length() > 0) {
                builder.append(", ");
            }
            builder.append(value.toLowerCase(Locale.ROOT));
        }
        return builder.toString();
    }

    private void sendLines(List<String> lines) {
        sendOnClientThread(() -> lines);
    }

    private void sendOnClientThread(Supplier<List<String>> lines) {
        Handler.onClientThread(() -> {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer == null) {
                return;
            }

            for (String line : lines.get()) {
                OwnChat.show(line);
            }
        });
    }
}
