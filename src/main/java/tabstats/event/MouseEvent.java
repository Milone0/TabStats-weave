package tabstats.event;

import org.lwjgl.input.Mouse;

/** The mouse was moved, clicked or scrolled while no screen is open. Cancelled, the game does not see it. */
public final class MouseEvent extends CancellableEvent {
    private final int dWheel = Mouse.getEventDWheel();

    /** How far the wheel was turned, 0 when it was not. */
    public int getDWheel() {
        return this.dWheel;
    }
}
