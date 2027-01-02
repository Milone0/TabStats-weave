package tabstats.util;

import tabstats.recorder.Recorder;

import java.util.Collection;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * The player's friends who are online, asked from the server with {@code /friend list} after joining
 * Hypixel. It lists them first, so the pages are read up to the first friend who is offline. The
 * answers to the mod's own requests are hidden from the chat. Who comes and goes later is followed by what
 * the chat says. Use it on the client thread.
 */
public final class FriendList {
    private static final FriendList INSTANCE = new FriendList();

    static final long BETWEEN_PAGES_MS = 3_000L;
    static final long TIMEOUT_MS = 6_000L;
    /** After this many requests without an answer it waits for longer, and gives up after {@link #MAX_ATTEMPTS}. */
    static final int ATTEMPTS_IN_A_ROW = 2;
    static final int MAX_ATTEMPTS = 6;
    static final long PAUSE_MS = 120_000L;
    /** How long an answer to a command of the player may take. */
    static final long TYPED_MS = 5_000L;
    /** 8 friends each. Nobody is to have commands sent for minutes because of a long list. */
    static final int MAX_PAGES = 25;

    private static final Pattern HEADLINE = Pattern.compile("^(?:<< )?Friends \\(Page (\\d{1,4}) of (\\d{1,4})\\)(?: >>)?$");
    /** "Hans is in a Bed Wars Game", "Hans is currently offline". */
    private static final Pattern FRIEND = Pattern.compile("^(\\w+)\\b.* is .*");
    private static final String OFFLINE = " is currently offline";
    private static final Pattern CAME_OR_WENT = Pattern.compile("^Friend > (?:\\[[^\\]]*\\] )?(\\w+) (joined|left)\\.$");
    private static final Pattern NO_FRIENDS = Pattern.compile("^You don't have any friends.*");
    private static final Pattern ADDED = Pattern.compile("^You are now friends with (?:\\[[^\\]]*\\] )?(\\w+)$");
    private static final Pattern REMOVED = Pattern.compile("^You removed (?:\\[[^\\]]*\\] )?(\\w+) from your friends list!$");
    /** The commands that print the list, not those that add or remove someone. */
    private static final Pattern LIST_COMMAND = Pattern.compile("(?i)^/(?:fl|f|friends?)(?: list)?(?: (\\d{1,4}))?$");

    private final Set<String> names = new LinkedHashSet<>();
    private String account;
    private int nextPage = 1;
    private int attempts;
    private boolean done;
    /** Whether an answer to the mod's own request is still to come. */
    private boolean waiting;
    private int requestedPage;
    private long requestedAt;
    /** The page the player asked for themselves, and when. */
    private int typedPage;
    private long typedAt;

    FriendList() {
    }

    public static FriendList get() {
        return INSTANCE;
    }

    public Collection<String> getNames() {
        return Collections.unmodifiableSet(this.names);
    }

    /** Starts over when another account is in use. */
    public void followAccount(String current) {
        if (!current.equals(this.account)) {
            this.account = current;
            reset();
        }
    }

    /** Forgets everything, to be asked again: nothing tells who came or went while the player was not on Hypixel. */
    public void reset() {
        this.names.clear();
        this.nextPage = 1;
        this.attempts = 0;
        this.done = false;
        this.waiting = false;
        this.requestedAt = 0L;
        this.typedAt = 0L;
    }

    /** @return the command to send now, or null when none is due */
    public String request(long now) {
        if (this.done || now - this.typedAt < TYPED_MS || now - this.requestedAt < delay()) {
            return null;
        }
        if (this.attempts >= MAX_ATTEMPTS) {
            this.done = true;
            this.waiting = false;
            Recorder.write("friends", "is", "gave up");
            return null;
        }

        this.attempts++;
        this.waiting = true;
        this.requestedAt = now;
        this.requestedPage = this.nextPage;
        Recorder.write("friends", "is", "asked", "page", this.nextPage, "attempt", this.attempts);
        return "/friend list " + this.nextPage;
    }

    private long delay() {
        if (!this.waiting) {
            return BETWEEN_PAGES_MS;
        }
        return this.attempts % ATTEMPTS_IN_A_ROW == 0 ? PAUSE_MS : TIMEOUT_MS;
    }

    /** Notes what the player sends: the answer to a list they ask for themselves is shown. */
    public void handleSentMessage(String message, long now) {
        Matcher command = message == null ? null : LIST_COMMAND.matcher(message.trim());
        if (command != null && command.matches()) {
            this.typedPage = command.group(1) == null ? 1 : Integer.parseInt(command.group(1));
            this.typedAt = now;
        }
    }

    /**
     * Offers a chat message of the server, without colour codes. A page of the list is a single one.
     *
     * @return true when it answers a request of the mod and should not reach the chat
     */
    public boolean handleChatMessage(String message, long now) {
        if (message == null) {
            return false;
        }

        boolean inPage = false;
        boolean isNext = false;
        boolean hidden = false;
        for (String raw : message.split("\n")) {
            String line = raw.trim();
            if (inPage) {
                Matcher friend = FRIEND.matcher(line);
                if (friend.matches() && line.endsWith(OFFLINE)) {
                    this.names.remove(friend.group(1));
                    // Not on a page further on that the player looked at
                    this.done |= isNext;
                } else if (friend.matches()) {
                    this.names.add(friend.group(1));
                }
                continue;
            }

            Matcher matcher = HEADLINE.matcher(line);
            if (matcher.matches()) {
                inPage = true;
                int page = Integer.parseInt(matcher.group(1));
                isNext = page == this.nextPage;
                if (page == this.typedPage && now - this.typedAt < TYPED_MS) {
                    this.typedAt = 0L;
                } else if (this.waiting && page == this.requestedPage) {
                    hidden = true;
                    this.waiting = false;
                }
                if (isNext) {
                    this.nextPage++;
                    this.attempts = 0;
                    this.done = page >= Math.min(MAX_PAGES, Integer.parseInt(matcher.group(2)));
                }
                continue;
            }
            matcher = CAME_OR_WENT.matcher(line);
            if (matcher.matches()) {
                if (matcher.group(2).equals("joined")) {
                    this.names.add(matcher.group(1));
                } else {
                    this.names.remove(matcher.group(1));
                }
                continue;
            }
            matcher = ADDED.matcher(line);
            if (matcher.matches()) {
                this.names.add(matcher.group(1));
                continue;
            }
            matcher = REMOVED.matcher(line);
            if (matcher.matches()) {
                this.names.remove(matcher.group(1));
            } else if (this.waiting && NO_FRIENDS.matcher(line).matches()) {
                hidden = true;
                this.waiting = false;
                this.done = true;
            }
        }

        if (inPage) {
            Recorder.write("friends", "is", "page", "hidden", hidden, "next", this.nextPage, "done", this.done, "online", this.names);
        }
        return hidden;
    }

    /** For the recording. */
    public String describe() {
        return this.names.size() + " online" + (this.done ? "" : ", not done") + ": " + this.names;
    }
}
