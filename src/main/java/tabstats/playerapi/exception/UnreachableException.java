package tabstats.playerapi.exception;

/** A stats source gave no answer at all. Unlike an error it did answer with, this is likely to go on for everyone. */
public class UnreachableException extends ApiRequestException {
    public UnreachableException(String message) {
        super(message);
    }
}
