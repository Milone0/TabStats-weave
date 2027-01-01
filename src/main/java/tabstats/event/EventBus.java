package tabstats.event;

import tabstats.util.Log;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;

/** Passes events on to the listeners, on the thread they happen on and in the order the listeners were added. */
public final class EventBus {
    private static final Map<Class<?>, List<Handler>> HANDLERS = new ConcurrentHashMap<>();

    private EventBus() {
    }

    /** Adds every {@link SubscribeEvent} method of the listener. */
    public static void subscribe(Object listener) {
        for (Method method : listener.getClass().getDeclaredMethods()) {
            if (!method.isAnnotationPresent(SubscribeEvent.class)) {
                continue;
            }
            if (method.getParameterCount() != 1) {
                throw new IllegalArgumentException(method + " needs exactly one parameter, the event");
            }
            method.setAccessible(true);
            HANDLERS.computeIfAbsent(method.getParameterTypes()[0], type -> new CopyOnWriteArrayList<>())
                    .add(new Handler(listener, method));
        }
    }

    static void post(Object event) {
        for (Handler handler : HANDLERS.getOrDefault(event.getClass(), Collections.emptyList())) {
            handler.call(event);
        }
    }

    private static final class Handler {
        private final Object listener;
        private final Method method;
        private volatile boolean failed;

        Handler(Object listener, Method method) {
            this.listener = listener;
            this.method = method;
        }

        /** What a listener throws must not get into Minecraft: it would end the connection or the game. */
        void call(Object event) {
            try {
                this.method.invoke(this.listener, event);
            } catch (InvocationTargetException ex) {
                Throwable cause = ex.getCause();
                if (cause instanceof VirtualMachineError) {
                    throw (VirtualMachineError) cause;
                }
                // Once, or a broken one would write 20 of them a second
                if (!this.failed) {
                    this.failed = true;
                    Log.error(this.method + " failed. Further failures of it are not logged", cause);
                }
            } catch (IllegalAccessException ex) {
                throw new IllegalStateException(ex);
            }
        }
    }
}
