package tabstats.shout;

import net.minecraft.client.Minecraft;
import net.minecraft.world.World;
import tabstats.TabStats;
import tabstats.config.ModConfig;
import tabstats.config.ShoutSettings;
import tabstats.playerapi.PlayerLookup;
import tabstats.playerapi.api.BlacklistTags;
import tabstats.util.GameTeams;
import tabstats.util.OwnChat;
import tabstats.util.ChatColor;
import tabstats.util.Gamemodes;
import tabstats.util.Handler;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Writes what the tab list shows into the chat, for the team: one message per player, the team
 * colour first and then the stat columns the tab shows - {@code Red: Hans STAR:412 FKDR:3.45}.
 *
 * <p>The lines go wherever the player is chatting right now - the team in a game, the party with
 * {@code /chat p}. Prefixed with {@code /shout} they go to everyone in the game instead; since
 * Hypixel allows one {@code /shout} a minute, that packs as much as fits into a single message.
 */
public final class Shouter {
    private static final String SHOUT_COMMAND = "/shout ";
    /** How many lines an auto shout sends at most: nobody asked for it, and more of them get a player muted. */
    static final int MAX_AUTO_LINES = 4;
    private static final String TEAM_SEPARATOR = " // ";

    private Shouter() {
    }

    /**
     * Call on the client thread.
     *
     * @param words      what followed "shout"
     * @param toEveryone sent through {@code /shout}, to the whole game
     * @param auto       started by the game itself rather than by a command
     */
    public static void run(String gamemode, String[] words, boolean toEveryone, boolean auto) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null || mc.thePlayer == null) {
            return;
        }

        ShoutRequest request = ShoutRequest.parse(words);
        if (request.getError() != null) {
            info(ChatColor.RED + request.getError() + ChatColor.GRAY + " Teams: "
                    + String.join(", ", GameTeams.words()) + ", or all");
            return;
        }

        if (!TabStats.isActive()) {
            info(ChatColor.RED + "TabStats is switched off - turn it on with /tabstats.");
            return;
        }

        boolean inGame = Gamemodes.isIn(gamemode);
        boolean namesOnly = !request.getNames().isEmpty() && !request.isEveryone() && request.getTeams().isEmpty();
        if (!inGame && !namesOnly) {
            info(ChatColor.RED + "You are not in a " + Gamemodes.pretty(gamemode) + " game.");
            return;
        }

        TabSnapshot snapshot = inGame ? TabSnapshot.take(gamemode) : null;
        List<ShoutPlayer> picked = new ArrayList<>();
        List<String> missing = new ArrayList<>();

        if (request.isGoodOnly()) {
            if (taggedOnly(auto) && !BlacklistTags.anyActive()) {
                info(ChatColor.GRAY + "Auto shout reports tagged players only, but no blacklist is on - see /tabstats -> Blacklists.");
                return;
            }
            int loading = pickGood(gamemode, snapshot, picked, taggedOnly(auto));
            if (loading > 0) {
                info(ChatColor.GRAY + "Left out, still loading: " + loading + (loading == 1 ? " player." : " players."));
            }
        } else {
            if (snapshot != null) {
                for (ShoutPlayer player : snapshot.getPlayers()) {
                    if (request.isEveryone() || request.getTeams().contains(player.getTeam())) {
                        picked.add(player);
                    }
                }
            }

            for (String name : request.getNames()) {
                ShoutPlayer found = snapshot == null ? null : snapshot.find(name);
                if (found == null) {
                    missing.add(name);
                } else if (!picked.contains(found)) {
                    picked.add(found);
                }
            }
        }

        if (missing.isEmpty()) {
            finish(picked, request, toEveryone, auto);
        } else {
            lookUp(missing, picked, request, gamemode, toEveryone);
        }
    }

    private static boolean taggedOnly(boolean auto) {
        return auto && ModConfig.getInstance().getShoutSettings().isAutoTaggedOnly();
    }

    /** @return how many players were passed over because their stats are not there yet */
    static int pickGood(String gamemode, TabSnapshot snapshot, List<ShoutPlayer> picked, boolean taggedOnly) {
        ShoutSettings settings = ModConfig.getInstance().getShoutSettings();
        String ownTeam = snapshot.getOwnTeam();
        int loading = 0;
        for (ShoutPlayer player : snapshot.getPlayers()) {
            if (player.isSelf()) {
                continue;
            }

            if (!settings.isIncludeOwnTeam() && ownTeam != null && ownTeam.equals(player.getTeam())) {
                continue;
            }

            if (!player.isLoaded()) {
                loading++;
                continue;
            }

            if (player.isFailed() && (!taggedOnly || player.isTagPending())) {
                // Nothing to judge them by. Taken out again before the shout, and named to the player
                picked.add(player);
                continue;
            }

            if (taggedOnly ? settings.hasAutoTag(player.getTagKinds())
                    : settings.isGood(gamemode, player.getNumbers(), player.isFlagged())) {
                picked.add(player);
            }
        }
        return loading;
    }

    /**
     * Named players the tab does not show are asked for, then everything goes out together - unless
     * the world changed meanwhile: the chat is another one by then.
     */
    private static void lookUp(List<String> names, List<ShoutPlayer> picked, ShoutRequest request,
                               String gamemode, boolean toEveryone) {
        final PlayerLookup.Result[] results = new PlayerLookup.Result[names.size()];
        final AtomicInteger remaining = new AtomicInteger(names.size());
        final World askedIn = Minecraft.getMinecraft().theWorld;

        for (int i = 0; i < names.size(); i++) {
            final int index = i;
            final String name = names.get(i);
            PlayerLookup.lookup(name, result -> {
                results[index] = result;
                if (remaining.decrementAndGet() != 0) {
                    return;
                }

                /* Reading the stats touches the column layout, which belongs to the client thread. */
                Handler.onClientThread(() -> {
                    if (Minecraft.getMinecraft().theWorld != askedIn) {
                        info(ChatColor.GRAY + "Nothing sent: you changed the world before the stats were there.");
                        return;
                    }

                    for (int j = 0; j < results.length; j++) {
                        PlayerLookup.Status status = results[j] == null ? PlayerLookup.Status.FAILED : results[j].getStatus();
                        if (saysSomething(status)) {
                            picked.add(fromLookup(results[j], gamemode));
                        } else {
                            info(ChatColor.RED + "Left out " + names.get(j) + ": " + status.getReason());
                        }
                    }
                    if (picked.isEmpty()) {
                        // Said above why, for each of them
                        return;
                    }
                    finish(picked, request, toEveryone, false);
                });
            });
        }
    }

    /**
     * Whether a lookup's outcome is worth telling the others: stats, a nick, or that there are none.
     * Any other means it did not get that far, which says nothing about the player.
     */
    static boolean saysSomething(PlayerLookup.Status status) {
        return status == PlayerLookup.Status.OK || status == PlayerLookup.Status.UNKNOWN_NAME
                || status == PlayerLookup.Status.NO_HYPIXEL_DATA;
    }

    private static ShoutPlayer fromLookup(PlayerLookup.Result result, String gamemode) {
        if (result.isOk()) {
            return ShoutPlayer.of(result.getName(), null, false, result.getPlayer(), gamemode, false);
        }

        return ShoutPlayer.unresolved(result.getName(), result.getStatus() == PlayerLookup.Status.UNKNOWN_NAME);
    }

    private static void finish(List<ShoutPlayer> picked, ShoutRequest request, boolean toEveryone, boolean auto) {
        if (picked.isEmpty()) {
            if (request.isGoodOnly()) {
                info(ChatColor.GRAY + (auto ? "Auto shout: no" : "No")
                        + (taggedOnly(auto) ? " tagged" : " good") + " players in this game."
                        + (auto ? "" : " The rules are under /tabstats -> Shout Settings."));
            } else {
                info(ChatColor.GRAY + "Nobody in this game matches that.");
            }
            return;
        }

        List<String> failed = takeOutFailed(picked);
        if (!failed.isEmpty()) {
            info(ChatColor.RED + "Left out, their stats could not be loaded: " + String.join(", ", failed));
        }
        if (picked.isEmpty()) {
            return;
        }

        Map<String, List<String>> teams = byTeam(picked, taggedOnly(auto));
        if (!toEveryone) {
            /* One line per player, since a player cannot send a line break inside a message. */
            List<String> lines = new ArrayList<>();
            for (Map.Entry<String, List<String>> team : teams.entrySet()) {
                for (String player : team.getValue()) {
                    lines.add(ShoutText.line(team.getKey(), player, ShoutText.MAX_MESSAGE_LENGTH));
                }
            }
            int sent = auto ? Math.min(lines.size(), MAX_AUTO_LINES) : lines.size();
            ChatQueue.send(lines.subList(0, sent));
            if (sent < lines.size()) {
                info(ChatColor.GRAY + "Auto shout sends " + MAX_AUTO_LINES + " players at most. Not sent:");
                for (String line : lines.subList(sent, lines.size())) {
                    info(ChatColor.WHITE + line);
                }
            }
            return;
        }

        int limit = ShoutText.MAX_MESSAGE_LENGTH - SHOUT_COMMAND.length();
        List<String> messages = new ArrayList<>();
        for (Map.Entry<String, List<String>> team : teams.entrySet()) {
            messages.addAll(ShoutText.pack(team.getKey(), team.getValue(), limit));
        }

        List<String> merged = ShoutText.merge(messages, TEAM_SEPARATOR, limit);
        ChatQueue.send(Collections.singletonList(SHOUT_COMMAND + merged.get(0)));
        if (merged.size() > 1) {
            info(ChatColor.GRAY + "/shout has a cooldown, so only one message went out. Not sent:");
            for (String line : merged.subList(1, merged.size())) {
                info(ChatColor.WHITE + line);
            }
        }
    }

    /**
     * Removes the players whose lookup failed: "(no stats)" would tell the others something about
     * them that nobody knows.
     *
     * @return their names
     */
    static List<String> takeOutFailed(List<ShoutPlayer> players) {
        List<String> names = new ArrayList<>();
        for (Iterator<ShoutPlayer> left = players.iterator(); left.hasNext(); ) {
            ShoutPlayer player = left.next();
            if (player.isFailed()) {
                names.add(player.getName());
                left.remove();
            }
        }
        return names;
    }

    /** Players grouped by team, the teams in the order they first appear - the order of the tab. */
    private static Map<String, List<String>> byTeam(List<ShoutPlayer> players, boolean withTag) {
        Map<String, List<String>> teams = new LinkedHashMap<>();
        for (ShoutPlayer player : players) {
            List<String> entries = teams.get(player.getTeam());
            if (entries == null) {
                entries = new ArrayList<>();
                teams.put(player.getTeam(), entries);
            }
            entries.add(player.describe(withTag));
        }
        return teams;
    }

    private static void info(String message) {
        OwnChat.tell(message);
    }
}
