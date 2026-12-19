package tabstats.playerapi.exception;

/**
 * The bordic.xyz cache has nothing on a player. Unlike a failed request this is an answer:
 * asking again a moment later gets the same one, so the player is not retried.
 */
public class NotCachedException extends PlayerNullException {
    public NotCachedException() {
        super();
    }
}
