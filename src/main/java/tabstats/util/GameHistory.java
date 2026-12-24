package tabstats.util;

import com.google.gson.JsonParseException;
import tabstats.config.ModConfig;

import java.io.File;
import java.io.IOException;
import java.nio.channels.FileChannel;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.StandardOpenOption;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;

/**
 * What {@link SessionStats} counted in one gamemode, kept per account and day in a file like
 * {@code bedwars-history.json}, for {@code /bw weekly}, {@code /bw monthly} and the same of the other
 * gamemodes. Days are those of the computer's time zone.
 *
 * <p>Only what is not saved yet is held in memory. A save adds that to the file as it is by then,
 * and holds a lock on {@code bedwars-history.json.lock} from reading to writing, so two games
 * running at once do not undo each other's counts.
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
    private static final String LOCK_SUFFIX = ".lock";
    /** A file lock only keeps other processes out; within this one, taking it twice is an error. */
    private static final Object IN_THIS_PROCESS = new Object();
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

    private static final long LOCK_WAIT_MS = 5_000L;
    private static final long LOCK_RETRY_MS = 20L;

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
        return BY_GAMEMODE.computeIfAbsent(gamemode, name -> {
            GameHistory history = new GameHistory(
                    new File(ModConfig.getInstance().getFile().getAbsoluteFile().getParentFile(),
                            name.toLowerCase(Locale.ROOT) + FILENAME_END),
                    save -> Handler.schedule(save, SAVE_DELAY_MS));
            /* The game may be closed before the delay is over. */
            Runtime.getRuntime().addShutdownHook(new Thread(
                    () -> history.close(SessionStats.of(name), System.currentTimeMillis()), "TabStats-History"));
            return history;
        });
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
        Accounts all = locked(this::read);
        synchronized (this.pendingLock) {
            addAll(all, this.pending);
        }

        TreeMap<LocalDate, Map<String, Integer>> days = new TreeMap<>();
        all.getOrDefault(account, new Days()).forEach((day, results) -> {
            LocalDate date = parseDay(day);
            if (date != null) {
                days.put(date, results);
            }
        });
        LocalDate today = dayOf(now);
        LocalDate from = period.firstDay(today);
        /* An account without any history starts being counted today. */
        LocalDate firstCounted = days.isEmpty() ? today : days.firstKey();
        boolean complete = !firstCounted.isAfter(from);

        Total total = new Total(complete ? from : firstCounted, complete);
        for (Map<String, Integer> day : days.tailMap(from, true).values()) {
            for (GameResult result : GameResult.values()) {
                total.counts.add(result, day.getOrDefault(result.name(), 0));
            }
        }
        return total;
    }

    /** Null for a day somebody mistyped in the file, which then counts for nothing. */
    private static LocalDate parseDay(String day) {
        try {
            return LocalDate.parse(day);
        } catch (DateTimeParseException ex) {
            return null;
        }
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
            locked(() -> {
                Accounts all = read();
                addAll(all, unsaved);
                ModConfig.writeAtomically(this.file, Handler.getGson().toJson(all));
                return all;
            });
        } catch (IOException ex) {
            /* Kept for the save that follows the next result. */
            synchronized (this.pendingLock) {
                addAll(this.pending, unsaved);
            }
            Log.warn("Could not save the stats history to " + this.file, ex);
        }
    }

    private interface FileAction {
        Accounts run() throws IOException;
    }

    /**
     * Runs {@code action} while no other game is at the file. The lock is on a file of its own, as
     * the history itself is replaced by every save. Where files cannot be locked at all, it runs
     * without: counts that may be off after two games at once beat none.
     */
    private Accounts locked(FileAction action) throws IOException {
        Path folder = this.file.getAbsoluteFile().getParentFile().toPath();
        synchronized (IN_THIS_PROCESS) {
            Files.createDirectories(folder);
            FileChannel channel = null;
            try {
                channel = FileChannel.open(folder.resolve(this.file.getName() + LOCK_SUFFIX),
                        StandardOpenOption.CREATE, StandardOpenOption.WRITE);
                // Given back when the channel is closed
                if (!lockInTime(channel)) {
                    Log.warn("Another game holds the lock on " + this.file + " - going on without");
                }
            } catch (IOException ex) {
                Log.warn("Could not lock " + this.file + " - going on without", ex);
            }

            try {
                return action.run();
            } finally {
                if (channel != null) {
                    channel.close();
                }
            }
        }
    }

    /** Not forever: a game that hangs with the lock in hand would keep this one from closing. */
    private static boolean lockInTime(FileChannel channel) throws IOException {
        long giveUpAt = System.nanoTime() + TimeUnit.MILLISECONDS.toNanos(LOCK_WAIT_MS);
        while (channel.tryLock() == null) {
            if (System.nanoTime() - giveUpAt >= 0L) {
                return false;
            }
            try {
                Thread.sleep(LOCK_RETRY_MS);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
                return false;
            }
        }
        return true;
    }

    private Accounts read() throws IOException {
        if (!this.file.exists()) {
            return new Accounts();
        }

        String text = new String(Files.readAllBytes(this.file.toPath()), StandardCharsets.UTF_8);
        try {
            Accounts all = Handler.getGson().fromJson(text, Accounts.class);
            return all == null ? new Accounts() : withoutNulls(all);
        } catch (JsonParseException ex) {
            /* Moved aside rather than written over: it may still be mended by hand. */
            File aside = new File(this.file.getPath() + UNREADABLE_SUFFIX);
            Files.move(this.file.toPath(), aside.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Log.warn("The stats history is not valid JSON and starts over. The old one is kept as " + aside, ex);
            return new Accounts();
        }
    }

    /** Drops every null a hand edit may have left, so nothing else has to look out for them. */
    private static Accounts withoutNulls(Accounts all) {
        all.values().removeIf(Objects::isNull);
        for (Days days : all.values()) {
            days.values().removeIf(Objects::isNull);
            days.values().forEach(results -> results.values().removeIf(Objects::isNull));
        }
        return all;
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
