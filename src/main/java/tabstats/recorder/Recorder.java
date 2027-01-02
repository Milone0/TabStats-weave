package tabstats.recorder;

import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;

import tabstats.util.Log;

import java.io.BufferedWriter;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.regex.Pattern;

/**
 * Writes down what the mod saw and what it made of it, so that the two can be compared afterwards.
 * Off unless switched on with {@code /ts record start}, see {@link RecordCommand}. One JSON object a line: the time in {@code t}, what it is
 * in {@code k}. API keys are never handed to it.
 *
 * <p>May be called from any thread and never blocks: a thread of its own writes the file, and when that
 * cannot keep up, lines are dropped and counted.
 */
public final class Recorder {
    private static final int MAX_WAITING = 50_000;
    /** Hours of play. Of one file: each start of the game begins a new one, and the player is told so each time. */
    static final long MAX_BYTES = 500L * 1024 * 1024;
    private static final long FLUSH_MS = 1_000L;

    private static final Pattern REWARD_SECRET = Pattern.compile(
            "([?&]_csrf=|claim\\?option=[^&\\s]*&id=|claim-reward/(?!claim\\?))[^&\\s\u00a7]+");

    private static volatile Recorder current;

    private final File file;
    private final long maxBytes;
    private final BlockingQueue<JsonObject> waiting = new LinkedBlockingQueue<>(MAX_WAITING);
    /** What {@link #changed} wrote last, by kind and id. */
    private final Map<String, String> last = new HashMap<>();
    private final Thread writer;
    private volatile boolean closing;
    private int dropped;

    private Recorder(File file, long maxBytes) {
        this.file = file;
        this.maxBytes = maxBytes;
        this.writer = new Thread(this::writeAll, "TabStats-Recorder");
        this.writer.setDaemon(true);
    }

    public static boolean isOn() {
        return current != null;
    }

    /** The file being written, or null. */
    public static File file() {
        Recorder recorder = current;
        return recorder == null ? null : recorder.file;
    }

    /** Starts a new file in the folder, unless one is being written already. */
    public static void start(File folder) {
        start(folder, MAX_BYTES);
    }

    static synchronized void start(File folder, long maxBytes) {
        if (current != null) {
            return;
        }
        String name = new SimpleDateFormat("yyyy-MM-dd_HH-mm-ss").format(new Date());
        Recorder recorder = new Recorder(new File(folder, name + ".jsonl"), maxBytes);
        recorder.writer.start();
        current = recorder;
    }

    /** Ends the recording and waits a moment for what is still to be written. */
    public static void stop() {
        Recorder recorder;
        synchronized (Recorder.class) {
            recorder = current;
            current = null;
        }
        if (recorder == null) {
            return;
        }
        recorder.closing = true;
        try {
            recorder.writer.join(3_000L);
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
        }
    }

    /** @param namesAndValues in turn; a null value is left out */
    public static void write(String kind, Object... namesAndValues) {
        Recorder recorder = current;
        if (recorder != null) {
            recorder.add(kind, namesAndValues);
        }
    }

    /** Writes a value only when it is another one than the last of this kind and id. */
    public static void changed(String kind, String id, String value) {
        Recorder recorder = current;
        if (recorder == null) {
            return;
        }
        synchronized (recorder.last) {
            if (String.valueOf(value).equals(recorder.last.put(kind + '\n' + id, String.valueOf(value)))) {
                return;
            }
        }
        recorder.add(kind, "id", id, "v", value);
    }

    /** A new world: everything is written again, so that each can be read on its own. */
    public static void forget() {
        Recorder recorder = current;
        if (recorder != null) {
            synchronized (recorder.last) {
                recorder.last.clear();
            }
        }
    }

    /** Without the token and the id of a reward: whoever has them can claim it, as long as nobody has. */
    static String withoutToken(String text) {
        return REWARD_SECRET.matcher(text).replaceAll("$1...");
    }

    public static void problem(String message, Throwable cause) {
        if (current == null) {
            return;
        }
        StringWriter trace = new StringWriter();
        if (cause != null) {
            cause.printStackTrace(new PrintWriter(trace, true));
        }
        write("problem", "text", message, "trace", cause == null ? null : trace.toString());
    }

    private void add(String kind, Object... namesAndValues) {
        JsonObject line = new JsonObject();
        line.addProperty("t", System.currentTimeMillis());
        line.addProperty("k", kind);
        for (int i = 0; i + 1 < namesAndValues.length; i += 2) {
            String name = (String) namesAndValues[i];
            Object value = namesAndValues[i + 1];
            if (value instanceof JsonObject) {
                line.add(name, (JsonObject) value);
            } else if (value instanceof Number) {
                line.add(name, new JsonPrimitive((Number) value));
            } else if (value instanceof Boolean) {
                line.add(name, new JsonPrimitive((Boolean) value));
            } else if (value != null) {
                line.addProperty(name, withoutToken(value.toString()));
            }
        }
        synchronized (this.waiting) {
            if (!this.waiting.offer(line)) {
                this.dropped++;
            }
        }
    }

    private int takeDropped() {
        synchronized (this.waiting) {
            int count = this.dropped;
            this.dropped = 0;
            return count;
        }
    }

    private void writeAll() {
        try {
            Files.createDirectories(this.file.getParentFile().toPath());
            try (BufferedWriter out = Files.newBufferedWriter(this.file.toPath(), StandardCharsets.UTF_8)) {
                long written = 0L;
                long flushedAt = System.currentTimeMillis();
                while (true) {
                    JsonObject line = this.waiting.poll(FLUSH_MS / 4, TimeUnit.MILLISECONDS);
                    if (line == null && this.closing) {
                        return;
                    }
                    if (line != null) {
                        String text = line.toString();
                        out.write(text);
                        out.write('\n');
                        written += text.length() + 1L;
                    }
                    int lost = takeDropped();
                    if (lost > 0) {
                        out.write("{\"t\":" + System.currentTimeMillis() + ",\"k\":\"dropped\",\"n\":" + lost + "}\n");
                    }
                    if (written > this.maxBytes) {
                        out.write("{\"t\":" + System.currentTimeMillis() + ",\"k\":\"full\"}\n");
                        end();
                        return;
                    }
                    // A crash of the game loses no more than the last second
                    if (System.currentTimeMillis() - flushedAt >= FLUSH_MS) {
                        out.flush();
                        flushedAt = System.currentTimeMillis();
                    }
                }
            }
        } catch (IOException | RuntimeException ex) {
            end();
            Log.warn("The recording ended", ex);
        } catch (InterruptedException ex) {
            end();
        }
    }

    private void end() {
        synchronized (Recorder.class) {
            if (current == this) {
                current = null;
            }
        }
    }
}
