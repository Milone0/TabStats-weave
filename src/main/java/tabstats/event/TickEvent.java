package tabstats.event;

public final class TickEvent {
    private TickEvent() {
    }

    /** The game has done one of its 20 ticks a second. */
    public static final class Post {
        static final Post INSTANCE = new Post();

        private Post() {
        }
    }
}
