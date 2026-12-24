package tabstats.util;

import com.google.gson.JsonParseException;
import tabstats.config.ModConfig;

import java.io.File;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * What {@link SessionStats} counted in one gamemode, kept per account and day in a file like
 * {@code bedwars-history.json}, for {@code /bw weekly}, {@code /bw monthly} and the same of the other
 * gamemodes. Days are those of the computer's time zone.
 *
 * <p>Only what is not saved yet is held in memory. A save adds that to the file as it is by then,
 * so two games running at once do not undo each other's counts.
 */
public final class GameHistory {
    public enum Period {
        WEEK,
        MONTH;

        /** Monday, or the first of the month. */
        LocalDate firstDay(LocalDate today) {
            return this == WEEK
                    ? today.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))
                    : today.withDayOfMonth(1);
        }
    }

    public static final class Total {
        private final GameCounts counts = new GameCounts();
        private final LocalDate since;
        private final boolean complete;

        private Total(LocalDate since, boolean complete) {
            this.since = since;
            this.complete = complete;
        }

        public GameCounts getCounts() {
            return this.counts;
        }

        /** The first day the counts cover. */
        public LocalDate getSince() {
            return this.since;
        }

        /** False when the first day ever counted for the account is later than the start of the period. */
        public boolean isComplete() {
            return this.complete;
        }
    }

    private static final String FILENAME_END = "-history.json";
    private static final String UNREADABLE_SUFFIX = ".unreadable";
    /** A fight brings many results at once, which then share one write. */
    private static final long SAVE_DELAY_MS = 5_000L;

    /** Day (2026-12-24), then the name of the result, to how often it happened. */
    private static final class Days extends TreeMap<String, TreeMap<String, Integer>> {
    }

    /** What the file holds: the days of each account. */
    private static final class Accounts extends TreeMap<String, Days> {
    }

    private static final Map<String, GameHistory> BY_GAMEMODE = new HashMap<>();

    private final File file;
    private final Consumer<Runnable> later;

    /** Guards the two fields below, and is never held while the file is read or written. */
    private final Object pendingLock = new Object();
    private Accounts pending = new Accounts();
    private boolean saveScheduled;

    /** @param later runs a save after a while, away from the client thread */
    GameHistory(File file, Consumer<Runnable> later) {
        this.file = file;
        this.later = later;
    }

    /** @param gamemode one of the names in {@link Gamemodes} */
    public static synchronized GameHistory of(String gamemode) {
        GameHistory created = BY_GAMEMODE.get(gamemode);
        if (created == null) {
            created = new GameHistory(
                    new File(ModConfig.getInstance().getFile().getAbsoluteFile().getParentFile(),
                            gamemode.toLowerCase(Locale.ROOT) + FILENAME_END),
                    save -> Handler.schedule(save, SAVE_DELAY_MS));
            final GameHistory history = created;
            /* The game may be closed before the delay is over. */
            Runtime.getRuntime().addShutdownHook(new Thread(
                    () -> history.close(SessionStats.of(gamemode), System.currentTimeMillis()), "TabStats-History"));
            BY_GAMEMODE.put(gamemode, created);
        }
        return created;
    }

    /** Does not touch the file, so it is fine on the client thread. */
    public void add(String account, GameResult result, int count, long now) {
        synchronized (this.pendingLock) {
            add(this.pending, account, dayOf(now).toString(), result.name(), count);
            if (this.saveScheduled) {
                return;
            }
            this.saveScheduled = true;
        }
        this.later.accept(this::save);
    }

    /** Reads the file, so not for the client thread. */
    public synchronized Total total(String account, Period period, long now) throws IOException {
        Accounts all = read();
        synchronized (this.pendingLock) {
            addAll(all, this.pending);
        }

        Days days = all.getOrDefault(account, new Days());
        LocalDate today = dayOf(now);
        LocalDate from = period.firstDay(today);
        /* An account without any history starts being counted today. */
        LocalDate firstCounted = days.isEmpty() ? today : LocalDate.parse(days.firstKey());
        boolean complete = !firstCounted.isAfter(from);

        Total total = new Total(complete ? from : firstCounted, complete);
        for (Map<String, Integer> day : days.tailMap(from.toString(), true).values()) {
            for (GameResult result : GameResult.values()) {
                total.counts.add(result, day.getOrDefault(result.name(), 0));
            }
        }
        return total;
    }

    /** The game is being closed: a game the player was already out of is lost now, and everything is written. */
    void close(SessionStats session, long now) {
        if (session != null) {
            session.leave(now);
        }
        save();
    }

    synchronized void save() {
        Accounts unsaved;
        synchronized (this.pendingLock) {
            unsaved = this.pending;
            this.pending = new Accounts();
            this.saveScheduled = false;
        }
        if (unsaved.isEmpty()) {
            return;
        }

        try {
            Accounts all = read();
            addAll(all, unsaved);
            Files.createDirectories(this.file.getAbsoluteFile().getParentFile().toPath());
            ModConfig.writeAtomically(this.file, Handler.getGson().toJson(all));
        } catch (IOException ex) {
            /* Kept for the save that follows the next result. */
            synchronized (this.pendingLock) {
                addAll(this.pending, unsaved);
            }
            Log.warn("Could not save the stats history to " + this.file, ex);
        }
    }

    private Accounts read() throws IOException {
        if (!this.file.exists()) {
            return new Accounts();
        }

        String text = new String(Files.readAllBytes(this.file.toPath()), StandardCharsets.UTF_8);
        try {
            Accounts all = Handler.getGson().fromJson(text, Accounts.class);
            return all == null ? new Accounts() : all;
        } catch (JsonParseException ex) {
            /* Moved aside rather than written over: it may still be mended by hand. */
            File aside = new File(this.file.getPath() + UNREADABLE_SUFFIX);
            Files.move(this.file.toPath(), aside.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Log.warn("The stats history is not valid JSON and starts over. The old one is kept as " + aside, ex);
            return new Accounts();
        }
    }

    private static void addAll(Accounts target, Accounts source) {
        source.forEach((account, days) -> days.forEach((day, results) -> results.forEach((result, count) ->
                add(target, account, day, result, count))));
    }

    private static void add(Accounts target, String account, String day, String result, int count) {
        target.computeIfAbsent(account, key -> new Days())
                .computeIfAbsent(day, key -> new TreeMap<>())
                .merge(result, count, Integer::sum);
    }

    private static LocalDate dayOf(long now) {
        return Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
