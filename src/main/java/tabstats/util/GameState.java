package tabstats.util;

import java.lang.ref.WeakReference;
import java.util.Locale;

/**
 * Where the player is in a game: in its pre-game lobby, playing, or past its end - and what of it the
 * mod has seen. One place to follow this, so that whoever needs it only has to read it.
 *
 * <p>Nothing tells it outright. It is put together from the world changing, the pre-game lobby
 * ({@link LobbyParties#isWaiting}), the banners in chat, and in Bed Wars the player's team in the tab
 * list, which only a game gives them. These come in no fixed order: the teams may be ahead of the
 * banner, and a game may be in another world than its lobby.
 *
 * <p>This says nothing about which game it is: other gamemodes have such lobbies and banners too, so
 * readers check {@link Gamemodes} themselves.
 *
 * <p>Told of every tick, and before and after every chat line: the first lines of a new world come
 * ahead of its first tick. Everything here runs on the client thread.
 */
public final class GameState {
    public enum Phase {
        /** In no game, or in one that was not recognised yet. */
        NONE,
        LOBBY,
        RUNNING,
        /** The result was shown. It stays like this until the world is left. */
        OVER
    }

    /** A game shows its teams this soon after its start, a move into another world included. */
    static final long START_MS = 15_000L;
    /**
     * A game that changed worlds right after its start was left if the new world is not known to be a
     * game by then. Longer than Hypixel is asked for an answer, or a slow one would end a running game.
     */
    static final long CONFIRM_MS = 30_000L;
    /** Whoever has not got their team back by then is out. A respawn takes 5 s, or 10 after coming back into the game. */
    static final long RESPAWN_MS = 15_000L;

    private static final GameState INSTANCE = new GameState();

    /** Weak, as the world is not to be kept in memory once it is left. */
    private WeakReference<Object> world = new WeakReference<>(null);
    /** Tells a world that is gone from none at all, which the reference alone does not. */
    private boolean inWorld;
    private int worldId;
    private int leaves;

    private Phase phase = Phase.NONE;
    private boolean waiting;
    private boolean sawStart;
    private long startedAt;
    /** Whether the world changed right after the start, and it is not known yet if that was the game's own. */
    private boolean moved;
    private String team;
    /** The same, but kept once the player is out. */
    private String ownTeam;
    /** Whether the player was seen in a team in this game. */
    private boolean hadTeam;
    /** When this world first showed teams, or 0. */
    private long teamsSince;
    private boolean respawning;
    private boolean dead;
    /** Since when a player who is {@link #respawning} has been without their team. */
    private long teamlessSince;

    GameState() {
    }

    public static GameState get() {
        return INSTANCE;
    }

    /**
     * Notices a change of worlds. It ends the game, unless that has only just started and showed no
     * teams yet: then this may be the move from the lobby into the game itself. Should it have been
     * left instead, {@link #observe} finds the player in a lobby.
     *
     * @param current null when disconnected
     */
    public void enterWorld(Object current, long now) {
        if (current == this.world.get() && (current != null) == this.inWorld) {
            return;
        }

        boolean goesOn = current != null && this.phase == Phase.RUNNING && this.teamsSince == 0L && !this.dead
                && now - this.startedAt < START_MS;
        this.world = new WeakReference<>(current);
        this.inWorld = current != null;
        this.worldId++;
        this.waiting = false;
        if (goesOn) {
            this.moved = true;
        } else {
            this.leaves++;
            this.moved = false;
            enter(Phase.NONE);
        }
    }

    /**
     * @param active  whether the mod is on. What happens while it is off is not seen, so it knows of
     *                no game after that until something shows one
     * @param waiting whether the player is in a pre-game lobby
     * @param inLobby whether Hypixel said that this is no game, nor the pre-game lobby of one
     * @param inGame  whether this is known to be a supported game. Neither this nor {@code inLobby} right
     *                after a world change, and in the main lobby for good, as Hypixel is not asked there
     */
    public void observe(boolean active, boolean waiting, boolean inLobby, boolean inGame, long now) {
        if (!active) {
            this.waiting = false;
            this.moved = false;
            // A game that is over stays so, whatever is shown after it
            enter(this.phase == Phase.OVER ? Phase.OVER : Phase.NONE);
            return;
        }

        boolean began = waiting && !this.waiting;
        boolean ended = !waiting && this.waiting;
        this.waiting = waiting;
        if (began && this.teamsSince == 0L) {
            // Also after a start: that was some other banner, or the game was left for the next lobby
            enter(Phase.LOBBY);
        } else if (ended && this.phase == Phase.LOBBY) {
            start(true, now);
        } else if (!waiting && inLobby) {
            enter(Phase.NONE);
        } else if (this.moved && now - this.startedAt >= START_MS) {
            if (inGame) {
                this.moved = false;
            } else if (now - this.startedAt >= CONFIRM_MS) {
                enter(Phase.NONE);
            }
        }
    }

    /**
     * Offers what the tab list says about the teams. Only in a game that lists them or its pre-game
     * lobby, and only once that is known.
     *
     * @param teamsShown whether anyone is in a team, which nobody is before the start. Not just the
     *                   player: under a nick the mod did not see them take, theirs is not known
     * @param team       the player's team, null when they have none. That is so while they wait to respawn
     *                   as well, so only the chat, or not getting it back, tells that they are out
     */
    public void teams(boolean teamsShown, String team, long now) {
        if (team != null) {
            this.team = team;
            this.ownTeam = team;
            this.hadTeam = true;
            this.respawning = false;
        } else if (this.team != null) {
            if (!this.respawning) {
                this.respawning = true;
                this.teamlessSince = now;
            }
            if (this.dead || now - this.teamlessSince >= RESPAWN_MS) {
                this.team = null;
                this.respawning = false;
            }
        }
        if (!teamsShown || this.teamsSince != 0L) {
            return;
        }

        this.teamsSince = now;
        this.moved = false;
        if (this.phase == Phase.LOBBY) {
            start(true, now);
        } else if (this.phase == Phase.NONE) {
            start(false, now);
        } else if (now - this.startedAt >= START_MS) {
            this.sawStart = false;
        }
    }

    /** Offers a chat line of a game, for a start that no banner tells of. */
    public void offer(String gamemode, String line, long now) {
        if (Gamemodes.SKYWARS.equals(gamemode) && SkywarsSession.isStart(SessionStats.clean(line))) {
            started(now);
        }
    }

    /** A banner that may be the one of a start was shown. After the result, none is. */
    public void started(long now) {
        if (this.phase == Phase.LOBBY || this.phase == Phase.NONE) {
            start(this.phase == Phase.LOBBY, now);
        }
    }

    /** The result was shown. */
    public void over() {
        this.phase = Phase.OVER;
        this.moved = false;
    }

    /** The chat told of a death that the player does not come back from. */
    public void died() {
        if (this.phase == Phase.RUNNING) {
            this.dead = true;
            // Nobody dies in a lobby
            this.moved = false;
        }
    }

    private void start(boolean seen, long now) {
        this.phase = Phase.RUNNING;
        this.sawStart = seen;
        this.startedAt = now;
        this.moved = false;
    }

    /** Begins a phase other than {@link Phase#RUNNING}, with nothing kept of the game before. */
    private void enter(Phase next) {
        if (this.moved) {
            // The world change was no move into the game, so it was left with that
            this.leaves++;
        }
        this.phase = next;
        this.sawStart = false;
        this.moved = false;
        this.team = null;
        this.ownTeam = null;
        this.hadTeam = false;
        this.teamsSince = 0L;
        this.respawning = false;
        this.dead = false;
    }

    public Phase getPhase() {
        return this.phase;
    }

    /** A number that is another one in every world, to notice that whatever is known is of an old one. */
    public int getWorldId() {
        return this.worldId;
    }

    /**
     * Goes up whenever the player left whatever they were playing, known here or not. That is with a
     * change of worlds, but may turn out only later, see {@link #enterWorld}.
     */
    public int getLeaves() {
        return this.leaves;
    }

    /** Whether the player was there when this game started, rather than coming into a running one. */
    public boolean sawStart() {
        return this.sawStart;
    }

    /** The player's team, also while they respawn. Null without one, as in a mode that lists none or once they are out. */
    public String getTeam() {
        return this.team;
    }

    /** The team the player is or was in, also once they are out: those left of it are still no opponents. Null if never known. */
    public String getOwnTeam() {
        return this.ownTeam;
    }

    /** When the running game started, or was found running. Another one for every game. */
    public long getStartedAt() {
        return this.startedAt;
    }

    /** When this world first showed teams, or 0. */
    public long getTeamsSince() {
        return this.teamsSince;
    }

    /** Whether the player is dead, but comes back. Known only in a game that lists teams. */
    public boolean isRespawning() {
        return this.respawning && !this.dead;
    }

    /** Whether the player is out of the running game for good. */
    public boolean isOut() {
        return this.phase == Phase.RUNNING && (this.dead || this.hadTeam && this.team == null);
    }

    /** A short summary for {@code /tabstats where}. */
    public String describe() {
        String text = this.phase.name().toLowerCase(Locale.ROOT);
        if (this.phase == Phase.RUNNING) {
            text += this.sawStart ? ", seen from the start" : ", start not seen";
        }
        if (this.team != null) {
            text += ", team " + this.team;
        }
        return text + (isOut() ? ", out" : isRespawning() ? ", respawning" : "");
    }
}
