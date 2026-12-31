package tabstats.config;

import com.google.gson.JsonObject;
import tabstats.util.Gamemodes;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * How {@code /bw shout}, {@code /sw shout} and {@code /duels shout} decide who is worth telling the team about, and whether it runs on its
 * own when a game starts.
 *
 * <p>A player is "good" when they reach the minimum of at least one rule - or of every rule, when
 * {@link #isMatchAll()} is set. A stat without a minimum is no rule at all, and with no rules left
 * everyone counts as good. Nicked and blacklist-tagged players can be let through regardless, since
 * a nick hides exactly the stats the rules would look at. Each gamemode has minimums of its own; the
 * rest holds for all, and auto shout runs in Bed Wars only.
 */
public final class ShoutSettings extends PlayerRules {
    private static final String AUTO_SHOUT = "AutoShout";
    private static final String AUTO_SHOUT_IN_SOLO = "AutoShoutInSolo";
    private static final String AUTO_TAGGED_ONLY = "AutoShoutTaggedOnly";
    private static final String AUTO_TAGS = "AutoShoutTags";
    private static final String INCLUDE_OWN_TEAM = "IncludeOwnTeam";

    private boolean autoShout;
    /** Off by default: Solo has no team chat, so the whole game would read along. */
    private boolean autoShoutInSolo;
    private boolean autoTaggedOnly;
    private boolean includeOwnTeam;

    public ShoutSettings() {
        super(AUTO_TAGS);
        setMinimum(Gamemodes.BEDWARS, "STAR", 400.0);
        setMinimum(Gamemodes.BEDWARS, "FKDR", 3.0);
        setMinimum(Gamemodes.SKYWARS, "STAR", 15.0);
        setMinimum(Gamemodes.SKYWARS, "KDR", 3.0);
        setMinimum(Gamemodes.DUELS, "WLR", 3.0);
    }

    public synchronized boolean isAutoShout() {
        return this.autoShout;
    }

    public synchronized void setAutoShout(boolean autoShout) {
        this.autoShout = autoShout;
    }

    /** Whether auto shout, when it is on, runs in Solo as well. */
    public synchronized boolean isAutoShoutInSolo() {
        return this.autoShoutInSolo;
    }

    public synchronized void setAutoShoutInSolo(boolean autoShoutInSolo) {
        this.autoShoutInSolo = autoShoutInSolo;
    }

    /** Whether auto shout goes by blacklist tags alone, instead of by who is good. */
    public synchronized boolean isAutoTaggedOnly() {
        return this.autoTaggedOnly;
    }

    public synchronized void setAutoTaggedOnly(boolean autoTaggedOnly) {
        this.autoTaggedOnly = autoTaggedOnly;
    }

    public synchronized boolean isIncludeOwnTeam() {
        return this.includeOwnTeam;
    }

    public synchronized void setIncludeOwnTeam(boolean includeOwnTeam) {
        this.includeOwnTeam = includeOwnTeam;
    }

    /** Shape written to config.json. */
    public synchronized Map<String, Object> toSerializable() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put(AUTO_SHOUT, this.autoShout);
        out.put(AUTO_SHOUT_IN_SOLO, this.autoShoutInSolo);
        out.put(AUTO_TAGGED_ONLY, this.autoTaggedOnly);
        out.put(INCLUDE_OWN_TEAM, this.includeOwnTeam);
        writeRules(out);
        return out;
    }

    /**
     * Reads what {@link #toSerializable()} wrote. Anything missing keeps its default; a stored
     * set of minimums replaces the default one entirely, so a rule that was removed stays removed.
     */
    public synchronized void loadFrom(JsonObject object) {
        if (object == null) {
            return;
        }

        this.autoShout = bool(object, AUTO_SHOUT, this.autoShout);
        this.autoShoutInSolo = bool(object, AUTO_SHOUT_IN_SOLO, this.autoShoutInSolo);
        this.autoTaggedOnly = bool(object, AUTO_TAGGED_ONLY, this.autoTaggedOnly);
        this.includeOwnTeam = bool(object, INCLUDE_OWN_TEAM, this.includeOwnTeam);
        loadRules(object);
    }
}
