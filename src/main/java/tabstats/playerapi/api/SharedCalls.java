package tabstats.playerapi.api;

import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.FutureTask;

/**
 * Lets whoever asks for something that is being fetched already wait for that answer, instead of
 * fetching it a second time.
 */
final class SharedCalls<K, V> {
    private final ConcurrentMap<K, FutureTask<V>> running = new ConcurrentHashMap<>();

    /**
     * What {@code call} returns, or an equal call that is under way.
     *
     * @throws ExecutionException with what the call threw as its cause
     */
    V get(K key, Callable<V> call) throws ExecutionException, InterruptedException {
        FutureTask<V> own = new FutureTask<>(call);
        FutureTask<V> earlier = this.running.putIfAbsent(key, own);
        if (earlier != null) {
            return earlier.get();
        }

        try {
            own.run();
        } finally {
            this.running.remove(key, own);
        }
        return own.get();
    }
}
