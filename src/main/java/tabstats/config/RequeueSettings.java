package tabstats.config;

import com.google.gson.JsonObject;
import tabstats.util.Gamemodes;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Whether a pre-game lobby is left for another one because of who waits in it, and which players those
 * are. They are told as for auto shout, but by minimums and tags of its own.
 */
public final class RequeueSettings extends PlayerRules {
    private static final String ENABLED = "Enabled";
    private static final String TAGGED_ONLY = "TaggedOnly";
    private static final String TAGS = "Tags";

    private boolean enabled;
    private boolean taggedOnly;

    public RequeueSettings() {
        super(TAGS);
        // Higher than for a shout: worth a warning is not yet worth another lobby
        setMinimum(Gamemodes.BEDWARS, "FKDR", 10.0);
        setMinimum(Gamemodes.SKYWARS, "KDR", 5.0);
        setMinimum(Gamemodes.DUELS, "WLR", 5.0);
    }

    public synchronized boolean isEnabled() {
        return this.enabled;
    }

    public synchronized void setEnabled(boolean enabled) {
        this.enabled = enabled;
    }

    /** Whether only blacklist tags count, instead of who is good. */
    public synchronized boolean isTaggedOnly() {
        return this.taggedOnly;
    }

    public synchronized void setTaggedOnly(boolean taggedOnly) {
        this.taggedOnly = taggedOnly;
    }

    /**
     * Whether a player is one to get away from.
     *
     * @param flagged nicked, or tagged by a blacklist
     */
    public synchronized boolean isDodged(String gamemode, Map<String, Double> values, boolean flagged, Set<TagKind> tags) {
        if (this.taggedOnly) {
            return hasAutoTag(tags);
        }
        // With no rule at all everybody would be good, and no lobby would do
        return hasMinimums(gamemode) ? isGood(gamemode, values, flagged) : flagged && isAlwaysShowFlagged();
    }

    /** Shape written to config.json. */
    synchronized Map<String, Object> toSerializable() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(ENABLED, this.enabled);
        out.put(TAGGED_ONLY, this.taggedOnly);
        writeRules(out);
        return out;
    }

    /** Reads what {@link #toSerializable()} wrote. Anything missing keeps its default. */
    synchronized void loadFrom(JsonObject object) {
        if (object == null) {
            return;
        }

        this.enabled = bool(object, ENABLED, this.enabled);
        this.taggedOnly = bool(object, TAGGED_ONLY, this.taggedOnly);
        loadRules(object);
    }
}
