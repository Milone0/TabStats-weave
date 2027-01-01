package tabstats.event;

/** Something a listener can keep from happening. Those after it are still told, and can see that it was cancelled. */
public abstract class CancellableEvent {
    private boolean cancelled;

    public boolean isCancelled() {
        return this.cancelled;
    }

    public void setCancelled(boolean cancelled) {
        this.cancelled = cancelled;
    }
}
