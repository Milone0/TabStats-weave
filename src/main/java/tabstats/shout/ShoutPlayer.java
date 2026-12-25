package tabstats.shout;

import tabstats.config.TagKind;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.api.BlacklistTags;
import tabstats.playerapi.api.stats.Stat;
import tabstats.util.StatFormatting;

import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** One player the way a shout reports them: team, name and the stats the tab shows, as plain text. */
public final class ShoutPlayer {
    private enum State { LOADING, FAILED, NICKED, DONE }

    private final String name;
    private final String team;
    private final boolean self;
    private final State state;
    /** The shown columns as {@code KEY:value}, in tab order. */
    private final List<String> shown;
    /** Every stat that reads as a number, shown or not, so a rule can use a hidden column too. */
    private final Map<String, Double> numbers;
    /** What the TAG cell reads: null without one, empty while the blacklists have not answered. */
    private final String tag;
    private final Set<TagKind> tagKinds;

    private ShoutPlayer(String name, String team, boolean self, State state, List<String> shown,
                        Map<String, Double> numbers, String tag, Set<TagKind> tagKinds) {
        this.name = name;
        this.team = team;
        this.self = self;
        this.state = state;
        this.shown = shown;
        this.numbers = numbers;
        this.tag = tag;
        this.tagKinds = tagKinds;
    }

    /**
     * @param name     as the game shows it now; after a rename the stats may still hold the old one
     * @param player   the cached stats, or null while they are still loading
     * @param nicked   known to be nicked even without stats - a chat reveal of a name nobody owns
     */
    public static ShoutPlayer of(String name, String team, boolean self, HPlayer player, String gamemode, boolean nicked) {
        if (nicked || (player != null && player.isNicked())) {
            return bare(name, team, self, State.NICKED);
        }

        if (player == null) {
            return bare(name, team, self, State.LOADING);
        }

        List<String> shown = new ArrayList<>();
        for (Stat stat : StatFormatting.configuredStats(player, gamemode)) {
            String value = ShoutText.plain(StatFormatting.valueOf(stat));
            if (value.isEmpty() || "-".equals(value)) {
                /* Nothing to say, like the empty cells of the tab: no tag, a hidden winstreak. */
                continue;
            }
            shown.add(StatFormatting.key(stat.getStatName()) + ":" + value);
        }

        Map<String, Double> numbers = new HashMap<>();
        String tag = null;
        for (Stat stat : StatFormatting.rawStats(player, gamemode)) {
            String key = StatFormatting.key(stat.getStatName());
            String value = ShoutText.plain(StatFormatting.valueOf(stat));
            if ("TAG".equals(key)) {
                tag = value;
                continue;
            }

            Double number = ShoutText.number(value);
            if (number != null) {
                numbers.put(key, number);
            }
        }

        /* A lookup that gave up says nothing about the player, unless a blacklist knows them. */
        State state = player.hasGameData() || hasTag(tag) ? State.DONE : State.FAILED;
        return new ShoutPlayer(name, team, self, state, Collections.unmodifiableList(shown),
                Collections.unmodifiableMap(numbers), tag,
                hasTag(tag) ? BlacklistTags.kindsOf(player.getUuid().toString()) : Collections.<TagKind>emptySet());
    }

    /** A player looked up by name who could not be resolved to any stats. */
    public static ShoutPlayer unresolved(String name, boolean nicked) {
        return bare(name, null, false, nicked ? State.NICKED : State.DONE);
    }

    private static ShoutPlayer bare(String name, String team, boolean self, State state) {
        return new ShoutPlayer(name, team, self, state, Collections.<String>emptyList(),
                Collections.<String, Double>emptyMap(), null, Collections.<TagKind>emptySet());
    }

    private static boolean hasTag(String tag) {
        return tag != null && !tag.isEmpty() && !"-".equals(tag);
    }

    public String getName() {
        return this.name;
    }

    /** The team name, or null outside a game. */
    public String getTeam() {
        return this.team;
    }

    public boolean isSelf() {
        return this.self;
    }

    public boolean isLoaded() {
        return this.state != State.LOADING;
    }

    /** Whether the stats could not be loaded and no blacklist has a tag, so that nothing is known about the player. */
    public boolean isFailed() {
        return this.state == State.FAILED;
    }

    /** Nicked or tagged by a blacklist: worth a warning whatever the stats say. */
    public boolean isFlagged() {
        return this.state == State.NICKED || hasTag(this.tag);
    }

    /** What the blacklists have on the player; empty for nothing. */
    public Set<TagKind> getTagKinds() {
        return this.tagKinds;
    }

    /** Whether the blacklists were asked about the player and none has answered yet. */
    public boolean isTagPending() {
        return this.tag != null && this.tag.isEmpty();
    }

    public Map<String, Double> getNumbers() {
        return this.numbers;
    }

    /**
     * The player as one entry of a chat message.
     *
     * @param withTag names the blacklist tag even when the TAG column is hidden, as it always is
     *                when there is nothing else to say
     */
    public String describe(boolean withTag) {
        switch (this.state) {
            case FAILED:
                return this.name + " (lookup failed)";
            case LOADING:
                return this.name + " (loading)";
            case NICKED:
                return this.name + " (nick)";
            default:
                boolean addTag = (withTag || this.shown.isEmpty()) && hasTag(this.tag)
                        && !this.shown.contains("TAG:" + this.tag);
                if (this.shown.isEmpty() && !addTag) {
                    return this.name + " (no stats)";
                }

                StringBuilder out = new StringBuilder(this.name);
                if (addTag) {
                    out.append(" TAG:").append(this.tag);
                }
                for (String stat : this.shown) {
                    out.append(' ').append(stat);
                }
                return out.toString();
        }
    }
}
