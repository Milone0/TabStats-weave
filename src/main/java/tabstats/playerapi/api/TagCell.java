package tabstats.playerapi.api;

import tabstats.playerapi.api.stats.Stat;
import tabstats.playerapi.api.stats.StatString;
import tabstats.util.Handler;
import tabstats.recorder.Recorder;

import java.util.UUID;

/**
 * The TAG cell of one player. It asks the blacklists by itself, fills in what they answer and
 * writes new tags into the chat. That takes nothing but the UUID, so it works for players without
 * stats as well.
 */
public final class TagCell {
    /** A failed lookup is tried again this often, this much later each time. */
    private static final int MAX_RETRIES = 3;
    private static final long RETRY_DELAY_MS = 15_000L;

    private final StatString stat = new StatString("TAG", "");
    private final String identity;
    private final String playerName;
    private int retries;

    private TagCell(String identity, String playerName) {
        this.identity = identity;
        this.playerName = playerName;
    }

    /**
     * Starts asking about a player.
     *
     * @return the cell, empty until a blacklist answered; null when none is on, or when the UUID
     *         is not one of a real account
     */
    public static Stat lookUp(UUID uuid, String playerName) {
        if (uuid.version() != 4 || !BlacklistTags.anyActive()) {
            return null;
        }

        TagCell cell = new TagCell(uuid.toString(), playerName);
        cell.ask();
        return cell.stat;
    }

    private void ask() {
        BlacklistTags.Tag cached = BlacklistTags.cached(this.identity);
        if (cached != null) {
            apply(cached);
            return;
        }

        BlacklistTags.lookUp(this.identity, answer -> {
            if (!answer.isPending()) {
                apply(answer);
            }
            if (!answer.isComplete() && this.retries < MAX_RETRIES) {
                // Some source did not answer: what the others said shows meanwhile
                this.retries++;
                Handler.schedule(this::askAgain, RETRY_DELAY_MS * this.retries);
            }
        });
    }

    private void askAgain() {
        // The blacklists may have been switched off meanwhile
        if (BlacklistTags.anyActive()) {
            ask();
        }
    }

    private void apply(BlacklistTags.Tag tag) {
        this.stat.setValue(tag.getDisplayValue());
        if (Recorder.isOn()) {
            Recorder.changed("tag", this.playerName, BlacklistTags.describe(this.identity));
        }
        BlacklistTags.announce(tag, this.playerName);
    }
}
