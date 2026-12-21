package tabstats.playerapi.exception;

public class BadJsonException extends Exception {
    public BadJsonException() {
        super("Hypixel API returned Bad Json. Maybe the API is down?");
    }

    /** For an API other than Hypixel's, or to say what exactly was wrong with the answer. */
    public BadJsonException(String message) {
        super(message);
    }
}
