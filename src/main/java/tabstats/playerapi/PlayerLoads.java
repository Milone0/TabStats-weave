package tabstats.playerapi;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Which players are being loaded, so no player is ever loaded twice at the same time - Hypixel
 * refuses the second request and then the player for another minute.
 *
 * <p>A player is claimed before a load starts, and stays claimed until it is through. Players there
 * is nothing to load for (NPCs, lobby bots) stay claimed without a load, so they are not asked for
 * every tick.
 */
final class PlayerLoads {
    /** One player's way through the API, retries included. */
    static final class Load {
        final UUID uuid;
        final String playerName;
        final String displayComponent;
        /** Only touched by the task the load currently runs on. */
        int attempt;
        /** Whether the lookup is in the version 2 statistics already. Touched like {@link #attempt}. */
        boolean countedAsV2;
        /** Whether the blacklists were asked ahead of the stats already. Touched like {@link #attempt}. */
        boolean tagAsked;
        /** Whether a task is working on it right now, rather than waiting for its turn or a retry. */
        private boolean running;
        private volatile boolean interrupted;

        private Load(UUID uuid, String playerName, String displayComponent) {
            this.uuid = uuid;
            this.playerName = playerName;
            this.displayComponent = displayComponent;
        }

        /** Whether everyone was released while this one was running, so it may have asked the wrong source. */
        boolean isInterrupted() {
            return this.interrupted;
        }
    }

    private final Set<UUID> claimed = ConcurrentHashMap.newKeySet();
    /** Guarded by this. */
    private final Map<UUID, Load> loads = new HashMap<>();

    /** False when the player is claimed already. */
    boolean claim(UUID uuid) {
        return this.claimed.add(uuid);
    }

    boolean isClaimed(UUID uuid) {
        return this.claimed.contains(uuid);
    }

    /** Gives up a claim. A load that is under way still finishes, and keeps a second one from starting. */
    void release(UUID uuid) {
        this.claimed.remove(uuid);
    }

    /** A new load for a player, or null when there is one already. */
    synchronized Load open(UUID uuid, String playerName, String displayComponent) {
        if (this.loads.containsKey(uuid)) {
            return null;
        }

        Load load = new Load(uuid, playerName, displayComponent);
        this.loads.put(uuid, load);
        return load;
    }

    /** Called when a load's turn has come; false when it was dropped while waiting. */
    synchronized boolean begin(Load load) {
        if (this.loads.get(load.uuid) != load) {
            return false;
        }

        load.running = true;
        load.interrupted = false;
        return true;
    }

    /** Puts a running load back to waiting. True when it was interrupted, so should not wait at all. */
    synchronized boolean pause(Load load) {
        load.running = false;
        return load.interrupted;
    }

    /** The load is through, and the player may be loaded again. */
    synchronized void finish(Load load) {
        if (this.loads.remove(load.uuid, load)) {
            this.claimed.remove(load.uuid);
        }
    }

    /** The load is through without anything to show; the claim stays, so the player is not asked for again. */
    synchronized void settle(Load load) {
        this.loads.remove(load.uuid, load);
    }

    /**
     * Drops the loads that wait for a retry, for a new world: whoever is in it is claimed again and
     * starts afresh, and nobody else is worth asking for. Claims without a load stay, so NPCs are
     * not asked for again.
     */
    synchronized void dropWaiting() {
        this.loads.values().removeIf(load -> {
            if (load.running) {
                return false;
            }
            this.claimed.remove(load.uuid);
            return true;
        });
    }

    /**
     * Lets everyone be loaded afresh, except for players whose request is out at this moment: those
     * keep their claim and are {@link Load#isInterrupted() told}. Loads still waiting are dropped.
     */
    synchronized void releaseIdle() {
        this.loads.values().removeIf(load -> !load.running);
        for (Load load : this.loads.values()) {
            load.interrupted = true;
        }
        this.claimed.retainAll(this.loads.keySet());
    }
}
