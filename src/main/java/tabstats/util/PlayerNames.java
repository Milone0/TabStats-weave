package tabstats.util;

import java.util.UUID;
import java.util.regex.Pattern;

/** What counts as a Minecraft player name, for everything that has to tell one from other text. */
public final class PlayerNames {
    private static final Pattern VALID = Pattern.compile("^[A-Za-z0-9_]{3,16}$");
    /** A few accounts from the early days have a shorter name than can be chosen now. */
    private static final Pattern VALID_ACCOUNT = Pattern.compile("^[A-Za-z0-9_]{1,16}$");

    private PlayerNames() {
    }

    public static boolean isValid(String name) {
        return name != null && VALID.matcher(name).matches();
    }

    /** Whether an account can have that name, if only one from the early days. */
    public static boolean isValidAccount(String name) {
        return name != null && VALID_ACCOUNT.matcher(name).matches();
    }

    /** The same with the UUID that came with the name: a real account's (version 4) may be one or two characters long. */
    public static boolean isValid(String name, UUID uuid) {
        return uuid != null && uuid.version() == 4
                ? isValidAccount(name)
                : isValid(name);
    }

    /** On Hypixel a version 1 UUID is always a nick's: there are no stats behind it, and Mojang knows it not. */
    public static boolean isNick(UUID uuid) {
        return uuid.version() == 1;
    }
}
