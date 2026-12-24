package tabstats.util;

import com.google.gson.JsonParseException;
import com.google.gson.reflect.TypeToken;
import tabstats.config.ModConfig;

import java.io.File;
import java.io.IOException;
import java.lang.reflect.Type;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.StandardCopyOption;
import java.time.DayOfWeek;
import java.time.Instant;
import java.time.LocalDate;
import java.time.ZoneId;
import java.time.temporal.TemporalAdjusters;
import java.util.Map;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * What {@link SessionStats} counted, kept per account and day in {@code bedwars-history.json}, for
 * {@code /bw weekly} and {@code /bw monthly}. Days are those of the computer's time zone.
 *
 * <p>Only what is not saved yet is held in memory. A save adds that to the file as it is by then,
 * so two games running at once do not undo each other's counts.
 */
public final class BedwarsHistory {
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
        private final BedwarsCounts counts = new BedwarsCounts();
        private final LocalDate since;
        private final boolean complete;

        private Total(LocalDate since, boolean complete) {
            this.since = since;
            this.complete = complete;
        }

        public BedwarsCounts getCounts() {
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

    private static final String FILENAME = "bedwars-history.json";
    private static final String UNREADABLE_SUFFIX = ".unreadable";
    /** A fight brings many results at once, which then share one write. */
    private static final long SAVE_DELAY_MS = 5_000L;
    /** Account, then day (2026-12-24), then the name of the result. */
    private static final Type FORMAT =
            new TypeToken<TreeMap<String, TreeMap<String, TreeMap<String, Integer>>>>() { }.getType();

    private static BedwarsHistory instance;

    private final File file;
    private final Consumer<Runnable> later;

    /** Guards the two fields below, and is never held while the file is read or written. */
    private final Object pendingLock = new Object();
    private TreeMap<String, TreeMap<String, TreeMap<String, Integer>>> pending = new TreeMap<>();
    private boolean saveScheduled;

    /** @param later runs a save after a while, away from the client thread */
    BedwarsHistory(File file, Consumer<Runnable> later) {
        this.file = file;
        this.later = later;
    }

    public static synchronized BedwarsHistory get() {
        if (instance == null) {
            BedwarsHistory history = new BedwarsHistory(
                    new File(ModConfig.getInstance().getFile().getAbsoluteFile().getParentFile(), FILENAME),
                    save -> Handler.schedule(save, SAVE_DELAY_MS));
            /* The game may be closed before the delay is over. */
            Runtime.getRuntime().addShutdownHook(new Thread(history::save, "TabStats-History"));
            instance = history;
        }
        return instance;
    }

    /** Does not touch the file, so it is fine on the client thread. */
    public void add(String account, BedwarsResult result, long now) {
        synchronized (this.pendingLock) {
            add(this.pending, account, dayOf(now).toString(), result.name(), 1);
            if (this.saveScheduled) {
                return;
            }
            this.saveScheduled = true;
        }
        this.later.accept(this::save);
    }

    /** Reads the file, so not for the client thread. */
    public synchronized Total total(String account, Period period, long now) throws IOException {
        TreeMap<String, TreeMap<String, TreeMap<String, Integer>>> all = read();
        synchronized (this.pendingLock) {
            addAll(all, this.pending);
        }

        TreeMap<String, TreeMap<String, Integer>> days = all.getOrDefault(account, new TreeMap<>());
        LocalDate today = dayOf(now);
        LocalDate from = period.firstDay(today);
        /* An account without any history starts being counted today. */
        LocalDate firstCounted = days.isEmpty() ? today : LocalDate.parse(days.firstKey());
        boolean complete = !firstCounted.isAfter(from);

        Total total = new Total(complete ? from : firstCounted, complete);
        for (Map<String, Integer> day : days.tailMap(from.toString(), true).values()) {
            for (BedwarsResult result : BedwarsResult.values()) {
                total.counts.add(result, day.getOrDefault(result.name(), 0));
            }
        }
        return total;
    }

    synchronized void save() {
        TreeMap<String, TreeMap<String, TreeMap<String, Integer>>> unsaved;
        synchronized (this.pendingLock) {
            unsaved = this.pending;
            this.pending = new TreeMap<>();
            this.saveScheduled = false;
        }
        if (unsaved.isEmpty()) {
            return;
        }

        try {
            TreeMap<String, TreeMap<String, TreeMap<String, Integer>>> all = read();
            addAll(all, unsaved);
            Files.createDirectories(this.file.getAbsoluteFile().getParentFile().toPath());
            ModConfig.writeAtomically(this.file, Handler.getGson().toJson(all));
        } catch (IOException ex) {
            /* Kept for the save that follows the next result. */
            synchronized (this.pendingLock) {
                addAll(this.pending, unsaved);
            }
            Log.warn("Could not save the Bed Wars history to " + this.file, ex);
        }
    }

    private TreeMap<String, TreeMap<String, TreeMap<String, Integer>>> read() throws IOException {
        if (!this.file.exists()) {
            return new TreeMap<>();
        }

        String text = new String(Files.readAllBytes(this.file.toPath()), StandardCharsets.UTF_8);
        try {
            TreeMap<String, TreeMap<String, TreeMap<String, Integer>>> all = Handler.getGson().fromJson(text, FORMAT);
            return all == null ? new TreeMap<>() : all;
        } catch (JsonParseException ex) {
            /* Moved aside rather than written over: it may still be mended by hand. */
            File aside = new File(this.file.getPath() + UNREADABLE_SUFFIX);
            Files.move(this.file.toPath(), aside.toPath(), StandardCopyOption.REPLACE_EXISTING);
            Log.warn("The Bed Wars history is not valid JSON and starts over. The old one is kept as " + aside, ex);
            return new TreeMap<>();
        }
    }

    private static void addAll(TreeMap<String, TreeMap<String, TreeMap<String, Integer>>> target,
                               TreeMap<String, TreeMap<String, TreeMap<String, Integer>>> source) {
        source.forEach((account, days) -> days.forEach((day, results) -> results.forEach((result, count) ->
                add(target, account, day, result, count))));
    }

    private static void add(TreeMap<String, TreeMap<String, TreeMap<String, Integer>>> target,
                            String account, String day, String result, int count) {
        target.computeIfAbsent(account, key -> new TreeMap<>())
                .computeIfAbsent(day, key -> new TreeMap<>())
                .merge(result, count, Integer::sum);
    }

    private static LocalDate dayOf(long now) {
        return Instant.ofEpochMilli(now).atZone(ZoneId.systemDefault()).toLocalDate();
    }
}
