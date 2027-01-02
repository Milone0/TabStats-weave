package tabstats.util;

import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Counts the full parties that joined the pre-game lobby, from its join and quit lines alone.
 *
 * <p>A pre-game lobby names nobody: every join line carries a made-up name,
 * {@code c8oxqbN5pHN has joined (13/16)!}. Two things still give a party away, both confirmed on
 * some 500 logged lobbies:
 * <ul>
 *   <li>Hypixel moves a party in as one, so its members' join lines arrive together. In Doubles
 *       two lines within the same second were the most common case by far, in 4v4v4v4 four.</li>
 *   <li>Hypixel moves a party out as one too, and its quit lines arrive together as well.</li>
 * </ul>
 * So join lines that follow each other within {@link #BURST_GAP_MS} make up one group, and a group
 * holds as many full parties as the team size fits into it. A stranger's quit line carries a new
 * made-up name, not the one they joined under (40 logs up to 2026-12-05: next to no match), so
 * leaving is told by timing alone: quit lines together, a team's worth of them, take a party off the
 * count. And the count never goes past what the players in the lobby, from the join lines' counts,
 * less the player's own party could make up.
 *
 * <p>The group the player themselves arrived in is their own party and never counted. Players who
 * were already in the lobby before the player came are not announced and cannot be counted
 * either. Everything here runs on the client thread.
 */
public final class LobbyParties {
    /**
     * Members of one party arrive within this of each other; a stranger rarely does. In the logs,
     * two join lines one second apart were no more common than two or five seconds apart - a party
     * is never spread that far - while the same second was eight times as common.
     */
    static final long BURST_GAP_MS = 500L;
    /**
     * How long after the player's own group the tab is given to list its members, before a group
     * bigger than a team is split by what the tab lists.
     */
    static final long SETTLE_MS = 1_500L;
    /** The player's own join line arrives together with the new world, so within this of it. */
    static final long ARRIVAL_MS = 2_000L;

    /** Made-up names are letters and digits like real ones, which keeps "Hans: has joined ..." out. */
    private static final Pattern JOIN = Pattern.compile("^([A-Za-z0-9_]{1,16}) has joined \\((\\d+)/\\d+\\)!$");
    private static final Pattern QUIT = Pattern.compile("^([A-Za-z0-9_]{1,16}) has quit!$");

    /** Tells of a pre-game lobby when the mod was switched on in one that nobody joins any more. */
    private static final Pattern COUNTDOWN = Pattern.compile("^The game starts in (\\d+) seconds?!$");
    /** The whole line is "We don't have enough players! Start cancelled." */
    private static final Pattern CANCELLED = Pattern.compile("^We don't have enough players!.*");
    /** A command sent this shortly before the start may arrive after it. */
    static final long START_MARGIN_MS = 1_500L;

    private static final LobbyParties INSTANCE = new LobbyParties();

    /** Join lines that may still be joined by more of the same party. */
    private final List<String> burst = new ArrayList<>();
    /** The names of {@link #burst} as the join lines spelled them, keyed like the burst. */
    private final Map<String, String> burstNames = new HashMap<>();
    /** Those of the burst whose name was written unreadably. */
    private final Set<String> burstStrangers = new HashSet<>();
    private long lastJoinAt;
    /**
     * What happened to the strangers, in order: the size of a closed group of join lines as a
     * positive number, that of a finished run of quit lines as a negative one. The order matters -
     * a party leaving can only take off one that came before it.
     */
    private final List<Integer> changes = new ArrayList<>();
    /** The other members of the player's own party, as their join lines named them. */
    private final Set<String> ownParty = new HashSet<>();
    /** Everybody whose join line was readable. Of those who write under that name, only the own party is among them. */
    private final Set<String> joined = new HashSet<>();
    /** How many join lines arrived together with the player's own, the player included. */
    private int ownBurstSize;
    /** The player's own group as the join lines spelled it, in their order, the player included. */
    private final List<String> ownBurst = new ArrayList<>();
    /** When the last join line of the player's own group arrived. */
    private long ownBurstAt;
    /** Own party members whose join line has not been handed out yet, see {@link #takeOwnPartyNames}. */
    private final List<String> ownPartyToReveal = new ArrayList<>();
    /**
     * Whether the own group is only presumed, as none of its names is known to be the player's: they
     * were nicked before the mod could see it. The player is then one of {@link #ownParty}.
     */
    private boolean ownPresumed;
    /** Members of {@link #ownParty} who have quit and not come back. */
    private final Set<String> ownAway = new HashSet<>();
    /**
     * Players in the lobby, from the count of the last join line less the quits since; -1 before
     * any join line.
     */
    private int players = -1;
    /** Quit lines under names never seen joining that may still be followed by more. */
    private int quitRun;
    private long lastQuitAt;
    /** Whether join lines or the countdown have been seen since the last reset, which means a pre-game lobby. */
    private boolean waiting;
    /** When the countdown runs out, or 0 while there is none. */
    private long startsAt;
    /** The world the counts belong to. Weak, or one left while the mod is off would stay in memory. */
    private WeakReference<Object> world = new WeakReference<>(null);
    /** Until when a join line may be the player's own, 0 once the lobby that was entered is gone. */
    private long arrivingUntil;

    public static LobbyParties get() {
        return INSTANCE;
    }

    /**
     * Starts over when the client has changed worlds since the last call. Call before every
     * {@link #offer} and every read. The world change is noticed here rather than in a tick: the
     * player's own join line arrives in the same breath as the new world, before any tick has run.
     */
    public void enterWorld(Object currentWorld) {
        enterWorld(currentWorld, System.currentTimeMillis());
    }

    void enterWorld(Object currentWorld, long now) {
        if (currentWorld != this.world.get()) {
            reset();
            this.world = new WeakReference<>(currentWorld);
            this.arrivingUntil = now + ARRIVAL_MS;
        }
    }

    /** The start of the game, or a new world: the lobby these parties were in is gone. */
    public void reset() {
        this.burst.clear();
        this.burstNames.clear();
        this.burstStrangers.clear();
        this.changes.clear();
        this.ownParty.clear();
        this.ownBurstSize = 0;
        this.ownBurst.clear();
        this.ownBurstAt = 0L;
        this.ownPartyToReveal.clear();
        this.ownPresumed = false;
        this.ownAway.clear();
        this.arrivingUntil = 0L;
        this.players = -1;
        this.quitRun = 0;
        this.lastQuitAt = 0L;
        this.lastJoinAt = 0L;
        this.waiting = false;
        this.startsAt = 0L;
        this.joined.clear();
    }

    /**
     * Offers a chat line, colours stripped.
     *
     * @param scrambled whether something in it was written unreadably, in §k
     * @param isSelf whether a name is the player's own, the nick included - the line naming it
     *               belongs to the player's own party
     * @param now    when the line arrived. Not when it was handled: a game that hangs for a moment
     *               handles all that came meanwhile at once, and strangers would pass for a party
     */
    public void offer(String strippedLine, boolean scrambled, Predicate<String> isSelf, long now) {
        if (strippedLine == null) {
            return;
        }

        String line = strippedLine.trim();
        Matcher join = JOIN.matcher(line);
        if (join.matches()) {
            onJoin(join.group(1), scrambled, isSelf, now);
            this.players = Integer.parseInt(join.group(2));
            return;
        }

        Matcher quit = QUIT.matcher(line);
        if (quit.matches()) {
            onQuit(quit.group(1), isSelf, now);
            return;
        }

        Matcher countdown = COUNTDOWN.matcher(line);
        if (countdown.matches()) {
            this.waiting = true;
            this.startsAt = now + Integer.parseInt(countdown.group(1)) * 1_000L;
        } else if (CANCELLED.matcher(line).matches()) {
            this.startsAt = 0L;
        }
    }

    private void onJoin(String name, boolean scrambled, Predicate<String> isSelf, long now) {
        this.waiting = true;
        closeBurstIfOver(isSelf, now);
        closeQuitRunIfOver(now);

        String key = key(name);
        if (!scrambled) {
            this.joined.add(key);
        }
        if (this.ownParty.contains(key)) {
            /* One of the player's own party, back again: not a stranger party, and worth showing again. */
            this.ownAway.remove(key);
            if (!this.ownPartyToReveal.contains(name)) {
                this.ownPartyToReveal.add(name);
            }
            return;
        }

        this.burst.add(key);
        this.burstNames.put(key, name);
        if (scrambled) {
            this.burstStrangers.add(key);
        }
        this.lastJoinAt = now;
    }

    private void onQuit(String name, Predicate<String> isSelf, long now) {
        closeBurstIfOver(isSelf, now);
        closeQuitRunIfOver(now);
        if (this.players > 0) {
            this.players--;
        }

        String key = key(name);
        if (this.ownParty.contains(key)) {
            this.ownAway.add(key);
            this.ownPartyToReveal.removeIf(pending -> key(pending).equals(key));
            return;
        }

        /* A stranger leaves under a new made-up name, so only the timing says who went together. */
        this.quitRun++;
        this.lastQuitAt = now;
    }

    private void closeQuitRunIfOver(long now) {
        if (this.quitRun > 0 && now - this.lastQuitAt > BURST_GAP_MS) {
            this.changes.add(-this.quitRun);
            this.quitRun = 0;
        }
    }

    /**
     * The full parties that joined after the player and are all still here.
     *
     * @param teamSize the players per team; below 2 there are no parties to count
     */
    public int fullParties(int teamSize, Predicate<String> isSelf, long now) {
        if (teamSize < 2) {
            return 0;
        }

        closeBurstIfOver(isSelf, now);
        closeQuitRunIfOver(now);
        int count = 0;
        for (int change : this.changes) {
            if (change > 0) {
                count += change / teamSize;
            } else {
                /* A team's worth of quits at once is taken for a counted party leaving. */
                count = Math.max(0, count - (-change) / teamSize);
            }
        }

        /* Never more parties than the players besides the own party could make up. */
        if (this.players >= 0) {
            count = Math.min(count, (this.players - ownPresent()) / teamSize);
        }
        return Math.max(0, count);
    }

    /** The player and the members of their own party who are still here. */
    private int ownPresent() {
        return (this.ownPresumed ? 0 : 1) + this.ownParty.size() - this.ownAway.size();
    }

    /** For the recording. */
    public String describe() {
        return (this.waiting ? "waiting" : "none") + (this.startsAt == 0L ? "" : ", starts at " + this.startsAt) + ", players " + this.players
                + ", own party " + this.ownParty + (this.ownPresumed ? " presumed" : "") + ", readable " + this.joined + ", groups " + this.changes;
    }

    /** Whether the client sits in a pre-game lobby, as its join lines or countdown tell. */
    public boolean isWaiting() {
        return this.waiting;
    }

    /**
     * Whether the countdown has run out, or is about to. SkyWars players are in their cages then, before
     * anything else tells of the start.
     */
    public boolean isStarting(long now) {
        return this.startsAt != 0L && now >= this.startsAt - START_MARGIN_MS;
    }

    /**
     * The other members of the player's own party, each handed out once - again after they quit
     * and came back. The pre-game lobby gives them no usable tab entry when they are nicked, but
     * their join line, unlike a stranger's, carries the name they play under.
     *
     * <p>Nothing comes out while the team size is unknown. A group bigger than one team holds
     * strangers who arrived in the same moment, like {@code LtSfGpQWP} after a party of four on
     * 2026-12-05. A party's join lines come one after the other, and the members who are not nicked
     * are listed in the tab under their real names - so the party is the run of lines from the first
     * listed member to the last, the player included. Only the unlisted names inside that run are
     * handed out; a nick at either end of it cannot be told from a stranger and stays hidden.
     *
     * @param teamSize the players per team; below 2 there is no party to show
     * @param listed   whether the tab lists a player under this name
     */
    public List<String> takeOwnPartyNames(int teamSize, Predicate<String> isSelf, long now, Predicate<String> listed) {
        closeBurstIfOver(isSelf, now);
        if (this.ownPartyToReveal.isEmpty() || teamSize < 2) {
            return Collections.emptyList();
        }

        if (this.ownBurstSize > teamSize) {
            if (now - this.ownBurstAt < SETTLE_MS) {
                return Collections.emptyList();
            }

            Set<String> party = partyRun(teamSize, isSelf, listed);
            for (String name : this.ownPartyToReveal) {
                if (!party.contains(key(name))) {
                    this.ownParty.remove(key(name));
                    this.ownAway.remove(key(name));
                }
            }
            this.ownPartyToReveal.removeIf(name -> !party.contains(key(name)));
        }

        List<String> names = new ArrayList<>(this.ownPartyToReveal);
        this.ownPartyToReveal.clear();
        return names;
    }

    /**
     * Whether somebody who wrote in this lobby is of the player's own party, also when they came later or are
     * nicked. The join line of a stranger has a made-up name, never the one they write under.
     */
    public boolean isOwnParty(String name) {
        return this.joined.contains(key(name));
    }

    /** The keys of the own group from its first listed member to its last, or none past a team. */
    private Set<String> partyRun(int teamSize, Predicate<String> isSelf, Predicate<String> listed) {
        int first = -1;
        int last = -1;
        for (int i = 0; i < this.ownBurst.size(); i++) {
            String name = this.ownBurst.get(i);
            if (isSelf.test(name) || listed.test(name)) {
                if (first < 0) {
                    first = i;
                }
                last = i;
            }
        }

        Set<String> run = new HashSet<>();
        if (first < 0 || last - first + 1 > teamSize) {
            return run;
        }

        for (String name : this.ownBurst.subList(first, last + 1)) {
            run.add(key(name));
        }
        return run;
    }

    private void closeBurstIfOver(Predicate<String> isSelf, long now) {
        if (this.burst.isEmpty() || now - this.lastJoinAt <= BURST_GAP_MS) {
            return;
        }

        List<String> members = new ArrayList<>(this.burst);
        Map<String, String> names = new HashMap<>(this.burstNames);
        List<String> strangers = new ArrayList<>(this.burstStrangers);
        this.burst.clear();
        this.burstNames.clear();
        this.burstStrangers.clear();

        /* Hypixel writes the made-up name of a stranger unreadably, but never one of the own party. */
        if (!strangers.isEmpty()) {
            this.changes.add(strangers.size());
            members.removeAll(strangers);
            if (members.isEmpty()) {
                return;
            }
        }

        /* The player's own party arrives together with the player - not someone to warn about. */
        if (members.stream().anyMatch(isSelf)) {
            if (this.ownPresumed) {
                // Strangers after all, who came just before
                this.changes.add(0, this.ownBurstSize);
                this.ownParty.clear();
                this.ownAway.clear();
                this.ownPresumed = false;
            }
            this.ownBurstSize = members.size();
            this.ownBurstAt = this.lastJoinAt;
            this.ownBurst.clear();
            for (String member : members) {
                this.ownBurst.add(names.get(member));
            }
            for (String member : members) {
                if (!isSelf.test(member) && this.ownParty.add(member)) {
                    this.ownPartyToReveal.add(names.get(member));
                }
            }
            return;
        }

        /* Nobody known, but arrived with the player: their party, under a nick the mod did not see them take. */
        if (this.ownBurstSize == 0 && this.lastJoinAt <= this.arrivingUntil) {
            this.ownPresumed = true;
            this.ownBurstSize = members.size();
            this.ownParty.addAll(members);
            return;
        }

        this.changes.add(members.size());
    }

    private static String key(String name) {
        return name.toLowerCase(Locale.ROOT);
    }
}
