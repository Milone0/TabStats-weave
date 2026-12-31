package tabstats.playerapi.exception;

/** Hypixel does not take the API key, so there is no use in asking again with it. */
public class KeyRejectedException extends ApiRequestException {
    public KeyRejectedException() {
        super("Hypixel rejected the API key");
    }
}
