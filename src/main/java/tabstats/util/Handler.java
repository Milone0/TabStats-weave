package tabstats.util;

import com.google.common.util.concurrent.ThreadFactoryBuilder;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.minecraft.client.Minecraft;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ThreadPoolExecutor;
import java.util.concurrent.TimeUnit;

public class Handler {
    private static final ExecutorService executorService = Executors.newFixedThreadPool(16,
        new ThreadFactoryBuilder().setNameFormat("TabStats-%d").setDaemon(true).build()
    );
    /**
     * For tasks that spend their time waiting for one shared answer: as many as one batch at Bordic
     * holds, since each waits on a thread of its own. The threads end when a lobby is through.
     */
    private static final ThreadPoolExecutor waitingService = new ThreadPoolExecutor(100, 100, 30L, TimeUnit.SECONDS,
        new LinkedBlockingQueue<>(),
        new ThreadFactoryBuilder().setNameFormat("TabStats-Waiting-%d").setDaemon(true).build()
    );

    static {
        waitingService.allowCoreThreadTimeOut(true);
    }

    /**
     * Only keeps time: a delayed task is handed to the pool once it is due, so waiting for a
     * retry never occupies one of the pool threads that the actual requests run on.
     */
    private static final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor(
        new ThreadFactoryBuilder().setNameFormat("TabStats-Scheduler").setDaemon(true).build()
    );
    private static final Gson GSON = new GsonBuilder()
            .setPrettyPrinting()
            .disableHtmlEscaping()
            .create();

    public static void asExecutor(Runnable runnable) {
        executorService.execute(logged(runnable));
    }

    /** Runs the task on the pool after {@code delayMs}, without blocking a pool thread meanwhile. */
    public static void schedule(Runnable runnable, long delayMs) {
        if (delayMs <= 0L) {
            asExecutor(runnable);
            return;
        }

        scheduler.schedule(() -> asExecutor(runnable), delayMs, TimeUnit.MILLISECONDS);
    }

    /**
     * As {@link #schedule}, for a task that mostly waits for a batch it shares with others: it
     * neither has to queue for the pool nor keeps others from it. Whoever sends a request per task
     * has to limit how many go out at once, as nothing here does.
     */
    public static void scheduleWaiting(Runnable runnable, long delayMs) {
        // Never from the calling thread, which may be the client's: starting a hundred threads takes a while
        scheduler.schedule(() -> waitingService.execute(logged(runnable)), Math.max(0L, delayMs), TimeUnit.MILLISECONDS);
    }

    /**
     * Runs the task on the client thread, which owns the chat, the player cache and the tab
     * list - right away when already on it, with the next tick otherwise.
     */
    public static void onClientThread(Runnable task) {
        Minecraft mc = Minecraft.getMinecraft();
        if (mc == null) {
            return;
        }

        if (mc.isCallingFromMinecraftThread()) {
            task.run();
        } else {
            mc.addScheduledTask(task);
        }
    }

    /**
     * Runs the task on the client thread after {@code delayMs}. It skips the pool, whose threads
     * may all be waiting for an answer from an API, so the task is not held up by them.
     */
    public static void scheduleOnClientThread(Runnable task, long delayMs) {
        scheduler.schedule(() -> onClientThread(task), delayMs, TimeUnit.MILLISECONDS);
    }

    public static Gson getGson() {
        return GSON;
    }

    /** An exception escaping a pool task would otherwise vanish without a trace. */
    private static Runnable logged(Runnable runnable) {
        return () -> {
            try {
                runnable.run();
            } catch (Throwable t) {
                Log.error("Uncaught exception in a background task", t);
            }
        };
    }
}
