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
import java.time.format.DateTimeParseException;
import java.time.temporal.TemporalAdjusters;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Objects;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * What {@link SessionStats} counted in one gamemode, kept per day in a file for each account like
 * {@code bedwars-history-<uuid>.json}, for {@code /bw weekly}, {@code /bw monthly} and the same of the other
 * gamemodes. Days are those of the computer's time zone.
 *
 * <p>Only what is not saved yet is held in memory. A save adds that to the file as it is by then.
 * Two games at once need no lock: they play on two accounts, so each has a file of its own.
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

    /** In place of a day: the days of a loss for leaving a game that the player may still come back into. */
    private static final String LEFT = "left";
    private static final String FILENAME_MIDDLE = "-history-";
    private static final String UNREADABLE_SUFFIX = ".unreadable";
    /** A fight brings many results at once, which then share one write. */
    private static final long SAVE_DELAY_MS = 5_000L;

    /** What a file holds: day (2026-12-24), then the name of the result, to how often it happened. And {@link #LEFT}. */
    private static final class Days extends TreeMap<String, TreeMap<String, Integer>> {
    }

    private static final Map<String, GameHistory> BY_GAMEMODE = new HashMap<>();

    private final File folder;
    private final String gamemode;
    private final Consumer<Runnable> later;

    /** Guards the two fields below, and is never held while a file is read or written. */
    private final Object pendingLock = new Object();
    /** By account: the player may switch it without closing the game. */
    private Map<String, Days> pending = new HashMap<>();
    private boolean saveScheduled;

    /** @param later runs a save after a while, away from the client thread */
    GameHistory(File folder, String gamemode, Consumer<Runnable> later) {
        this.folder = folder;
        this.gamemode = gamemode;
        this.later = later;
    }

    /** @param gamemode one of the names in {@link Gamemodes} */
    public static synchronized GameHistory of(String gamemode) {
        return BY_GAMEMODE.computeIfAbsent(gamemode, name -> {
            GameHistory history = new GameHistory(
                    ModConfig.getInstance().getFile().getAbsoluteFile().getParentFile(), name,
                    save -> Handler.schedule(save, SAVE_DELAY_MS));
            /* The game may be closed before the delay is over. */
            Runtime.getRuntime().addShutdownHook(new Thread(
                    () -> history.close(SessionStats.of(name), System.currentTimeMillis()), "TabStats-History"));
            return history;
        });
    }

    private File file(String account) {
        return new File(this.folder, this.gamemode.toLowerCase(Locale.ROOT) + FILENAME_MIDDLE + account + ".json");
    }

    /** Does not touch the file, so it is fine on the client thread. */
    public void add(String account, GameResult result, int count, long now) {
        add(account, dayOf(now).toString(), result.name(), count);
    }

    /** Notes a loss that coming back takes back, or with -1 that it is settled. As quick as {@link #add}. */
    void left(String account, int count, long at) {
        add(account, LEFT, dayOf(at).toString(), count);
    }

    /**
     * Settles what {@link #left} noted before Minecraft was restarted. Reads the file, so not for the
     * client thread.
     *
     * @param cameBack whether the loss is taken back
     */
    synchronized void settleLeft(String account, boolean cameBack) {
        Days all;
        try {
            all = read(file(account));
        } catch (IOException ex) {
            Log.warn("Could not read the stats history", ex);
            return;
        }

        all.getOrDefault(LEFT, new TreeMap<>()).forEach((day, count) -> {
            if (cameBack) {
                add(account, day, GameResult.LOSS.name(), -count);
            }
            add(account, LEFT, day, -count);
        });
    }

    private void add(String account, String day, String result, int count) {
        synchronized (this.pendingLock) {
            add(this.pending.computeIfAbsent(account, key -> new Days()), day, result, count);
            if (this.saveScheduled) {
                return;
            }
            this.saveScheduled = true;
        }
        this.later.accept(this::save);
    }

    /** Reads the file, so not for the client thread. */
    public synchronized Total total(String account, Period period, long now) throws IOException {
        Days all = read(file(account));
        synchronized (this.pendingLock) {
            addAll(all, this.pending.getOrDefault(account, new Days()));
        }

        TreeMap<LocalDate, Map<String, Integer>> days = new TreeMap<>();
        all.forEach((day, results) -> {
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

    /** The game is being closed: what the player was playing is lost, and everything is written. */
    void close(SessionStats session, long now) {
        if (session != null) {
            session.leave(now);
        }
        save();
    }

    synchronized void save() {
        Map<String, Days> unsaved;
        synchronized (this.pendingLock) {
            unsaved = this.pending;
            this.pending = new HashMap<>();
            this.saveScheduled = false;
        }
        unsaved.forEach(this::save);
    }

    private void save(String account, Days unsaved) {
        File file = file(account);
        try {
            Files.createDirectories(this.folder.toPath());
            Days all = read(file);
            addAll(all, unsaved);
            all.getOrDefault(LEFT, new TreeMap<>()).values().removeIf(count -> count == 0);
            all.remove(LEFT, new TreeMap<>());
            ModConfig.writeAtomically(file, Handler.getGson().toJson(all));
        } catch (IOException ex) {
            /* Kept for the save that follows the next result. */
            synchronized (this.pendingLock) {
                addAll(this.pending.computeIfAbsent(account, key -> new Days()), unsaved);
            }
            Log.warn("Could not save the stats history to " + file, ex);
        }
    }

    private static Days read(File file) throws IOException {
        if (!file.exists()) {
            return new Days();
        }

        String text = new String(Files.readAllBytes(file.toPath()), StandardCharsets.UTF_8);
        try {
            Days all = Handler.getGson().fromJson(text, Days.class);
            return all == null ? new Days() : withoutNulls(all);
        } catch (JsonParseException ex) {
            /* Moved aside rather than written over: it may still be mended by hand. */
            File aside = new File(file.getPath() + UNREADABLE_SUFFIX);
            Files.move(file.toPath(), aside.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Log.warn("The stats history is not valid JSON and starts over. The old one is kept as " + aside, ex);
            return new Days();
        }
    }

    /** Drops every null a hand edit may have left, so nothing else has to look out for them. */
    private static Days withoutNulls(Days all) {
        all.values().removeIf(Objects::isNull);
        all.values().forEach(results -> results.values().removeIf(Objects::isNull));
        return all;
    }

    private static void addAll(Days target, Days source) {
        source.forEach((day, results) -> results.forEach((result, count) -> add(target, day, result, count)));
    }

    private static void add(Days target, String day, String result, int count) {
        target.computeIfAbsent(day, key -> new TreeMap<>()).merge(result, count, Integer::sum);
    }

    private static LocalDate dayOf(long now) {
        return Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
