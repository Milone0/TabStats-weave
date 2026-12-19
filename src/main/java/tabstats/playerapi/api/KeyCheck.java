package tabstats.playerapi.api;

/** What an API made of a key when it was checked. */
public enum KeyCheck {
    VALID,
    INVALID,
    /** No answer that says either way: offline, the API down, or something unexpected. */
    UNREACHABLE
}
