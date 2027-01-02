package tabstats.util;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The names a player is likely to type: whoever just wrote to them or invited them, their party, the
 * players of this game and of the last one, and their friends ({@link FriendList}).
 *
 * <p>The party is followed by what the chat says about it. Use it on the client thread.
 */
public final class KnownNames {
    private static final KnownNames INSTANCE = new KnownNames();

    /** How long someone who wrote or invited counts as having just done so. */
    static final long CONTACT_MS = 10 * 60_000L;

    private static final Pattern RANK_TAG = Pattern.compile("\\[[^\\]]*\\] ?");
    private static final Pattern WROTE = Pattern.compile("^From (\\w+): .*");
    private static final Pattern INVITED = Pattern.compile("^(\\w+) has invited you to join (?:their|(\\w+)'s?) party!.*");

    private static final Pattern JOINED = Pattern.compile("^(\\w+) joined the party\\.$");
    private static final Pattern PARTY_CHAT = Pattern.compile("^Party > (\\w+): .*");
    private static final Pattern JOINED_OTHERS = Pattern.compile("^You have joined (\\w+)'s? party!$");
    /** The members a player finds on joining, or one part of the answer to {@code /party list}. */
    private static final Pattern MEMBERS = Pattern.compile("^(?:You'll be partying with|Party (?:Leader|Moderators|Members)): (.*)$");
    /** Above the answer to {@code /party list}. */
    private static final Pattern LIST_HEADLINE = Pattern.compile("^Party Members \\(\\d+\\)$");
    /** A large party may not be listed in full. */
    private static final Pattern MORE_MEMBERS = Pattern.compile(",? and \\d+ (?:other|more)\\b.*$");
    private static final Pattern LEFT = Pattern.compile(
            "^(\\w+) (?:has left the party|has been removed from the party|was removed from your party because they disconnected)\\.$");
    /** After {@code /party kickoffline}. */
    private static final Pattern KICKED_OFFLINE = Pattern.compile("^Kicked (.+) because they were offline\\.$");
    private static final Pattern LEADER_LEFT = Pattern.compile("^The party was transferred to (\\w+) because (\\w+) left$");
    /** Who leads the party, from the list, a warp, or a change of leaders. */
    private static final Pattern LEADER = Pattern.compile("^(?:(?:Party Leader[:,]|The party was transferred to) (\\w+)\\b.*"
            + "|\\w+ has promoted (\\w+) to Party Leader.*)$");
    /** The answer to a command that only the leader may use, like {@code /requeue}. */
    private static final String LEADER_ONLY = "Only the party leader can warp you into a game!";
    /** A leader whose name is not known. */
    private static final String SOMEBODY = "";
    private static final Pattern PARTY_OVER = Pattern.compile("^(?:You left the party\\.|The party was disbanded.*|\\w+ has disbanded the party!"
            + "|You have been kicked from the party by .*|You are not (?:currently )?in a party.*)$");

    /** When each last wrote or invited; the latest is at the end. */
    private final Map<String, Long> contacts = new LinkedHashMap<>();
    private final Set<String> party = new LinkedHashSet<>();
    /** Null without a party, or while nothing told who it is. */
    private String leader;
    private Set<String> round = new LinkedHashSet<>();
    private Set<String> lastRound = new LinkedHashSet<>();
    private long roundStartedAt;

    KnownNames() {
    }

    public static KnownNames get() {
        return INSTANCE;
    }

    /** Offers a chat message of the server, without colour codes. It may have several lines. */
    public void offer(String message, long now) {
        if (message == null) {
            return;
        }
        for (String line : message.split("\n")) {
            offerLine(RANK_TAG.matcher(line).replaceAll("").trim(), now);
        }
    }

    private void offerLine(String line, long now) {
        followLeader(line);
        Matcher matcher = WROTE.matcher(line);
        if (matcher.matches()) {
            contact(matcher.group(1), now);
            return;
        }
        matcher = INVITED.matcher(line);
        if (matcher.matches()) {
            // Whose party it is, should somebody else have invited
            contact(matcher.group(2), now);
            contact(matcher.group(1), now);
            return;
        }

        matcher = JOINED.matcher(line);
        if (!matcher.matches()) {
            matcher = PARTY_CHAT.matcher(line);
        }
        if (matcher.matches()) {
            this.party.add(matcher.group(1));
            return;
        }
        matcher = JOINED_OTHERS.matcher(line);
        if (matcher.matches()) {
            this.party.clear();
            this.party.add(matcher.group(1));
            return;
        }
        if (LIST_HEADLINE.matcher(line).matches()) {
            // Everyone in it is listed below, so whoever left unnoticed is not
            this.party.clear();
            return;
        }
        matcher = MEMBERS.matcher(line);
        if (matcher.matches()) {
            for (String word : MORE_MEMBERS.matcher(matcher.group(1)).replaceFirst("").split("\\W+")) {
                if (PlayerNames.isValid(word)) {
                    this.party.add(word);
                }
            }
            return;
        }
        matcher = LEADER_LEFT.matcher(line);
        if (matcher.matches()) {
            this.party.add(matcher.group(1));
            this.party.remove(matcher.group(2));
            return;
        }
        matcher = KICKED_OFFLINE.matcher(line);
        if (matcher.matches()) {
            this.party.removeAll(Arrays.asList(matcher.group(1).split("\\W+")));
            return;
        }
        matcher = LEFT.matcher(line);
        if (matcher.matches()) {
            this.party.remove(matcher.group(1));
        } else if (PARTY_OVER.matcher(line).matches()) {
            this.party.clear();
        }
    }

    /** Whether a line of the server, without colour codes, turns down a command because somebody else leads the party. */
    public static boolean isLeaderOnly(String line) {
        return line != null && line.trim().startsWith(LEADER_ONLY);
    }

    private void followLeader(String line) {
        Matcher matcher = LEADER.matcher(line);
        if (matcher.matches()) {
            this.leader = matcher.group(1) != null ? matcher.group(1) : matcher.group(2);
            return;
        }
        matcher = JOINED_OTHERS.matcher(line);
        if (matcher.matches()) {
            this.leader = matcher.group(1);
        } else if (isLeaderOnly(line)) {
            this.leader = SOMEBODY;
        } else if (PARTY_OVER.matcher(line).matches()) {
            this.leader = null;
        }
    }

    private void contact(String name, long now) {
        if (name != null) {
            // Taken out first, or it would keep its place
            this.contacts.remove(name);
            this.contacts.put(name, now);
        }
    }

    /** Whether a player is known to be in the party. */
    public boolean isInParty(String name) {
        return this.party.stream().anyMatch(name::equalsIgnoreCase);
    }

    /** Whether the player is in a party that somebody else leads, as far as it is known. */
    public boolean isLedByOther(Predicate<String> isSelf) {
        return this.leader != null && !isSelf.test(this.leader);
    }

    /** For the recording. */
    public String describe() {
        return "party " + this.party + ", leader " + this.leader + ", contacts " + this.contacts.keySet() + ", round " + this.round + ", last round " + this.lastRound;
    }

    /** Takes over the party as the server listed it, its leader first; empty when there is none. */
    public void setParty(Collection<String> members) {
        this.party.clear();
        this.party.addAll(members);
        this.leader = members.isEmpty() ? null : members.iterator().next();
    }

    /**
     * Notes the players of the game that started at {@code startedAt}. They stay known once they are out.
     *
     * @param sawStart whether the player was there at the start. If not, it may be the round they were in
     *                 before: coming back into a game looks like a new one
     */
    public void meet(Collection<String> players, long startedAt, boolean sawStart) {
        if (players.isEmpty()) {
            return;
        }
        if (this.roundStartedAt != startedAt) {
            this.roundStartedAt = startedAt;
            long known = players.stream().filter(this.round::contains).count();
            if (sawStart || known * 2 < players.size()) {
                this.lastRound = this.round;
                this.round = new LinkedHashSet<>();
            }
        }
        this.round.addAll(players);
    }

    /**
     * The names that start with what was typed, in any case, the likeliest first.
     *
     * @param lobby   who is known to wait in the same pre-game lobby
     * @param friends the player's friends who are online
     * @param skip    names not to offer, as the player's own
     * @return a name that is typed in full already comes last
     */
    public List<String> complete(String typed, Collection<String> lobby, Collection<String> friends, Predicate<String> skip, long now) {
        this.contacts.values().removeIf(at -> now - at >= CONTACT_MS);
        List<String> latestFirst = new ArrayList<>(this.contacts.keySet());
        Collections.reverse(latestFirst);

        String start = typed.toLowerCase(Locale.ROOT);
        // By the name in lower case, as someone may be known from several places
        Map<String, String> found = new LinkedHashMap<>();
        String full = null;
        for (Collection<String> names : Arrays.asList(latestFirst, this.party, lobby, this.round, this.lastRound, friends)) {
            for (String name : names) {
                String key = name.toLowerCase(Locale.ROOT);
                if (!key.startsWith(start) || skip.test(name)) {
                    continue;
                }
                if (key.equals(start)) {
                    full = full == null ? name : full;
                    continue;
                }
                found.putIfAbsent(key, name);
            }
        }
        List<String> all = new ArrayList<>(found.values());
        if (full != null) {
            all.add(full);
        }
        return all;
    }
}
