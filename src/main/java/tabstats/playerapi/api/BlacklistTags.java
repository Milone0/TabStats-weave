package tabstats.playerapi.api;

import net.minecraft.client.Minecraft;
import tabstats.TabStats;
import tabstats.config.ModConfig;
import tabstats.config.TagKind;
import tabstats.config.TagSource;
import tabstats.playerapi.HPlayer;
import tabstats.playerapi.StatWorld;
import tabstats.playerapi.api.UrchinAPI.UrchinReport;
import tabstats.playerapi.api.UrchinAPI.UrchinReportType;
import tabstats.playerapi.api.XadiaAPI.XadiaTag;
import tabstats.playerapi.exception.ApiRequestException;
import tabstats.playerapi.exception.BadJsonException;
import tabstats.util.ChatColor;
import tabstats.util.Handler;
import tabstats.util.Log;
import tabstats.util.OwnChat;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumMap;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentMap;
import java.util.function.Consumer;

/**
 * The blacklist tag of a player, put together from every tag source that is turned on: looked up in
 * batches, remembered per source for the session, and announced in chat the first time a tagged
 * player turns up.
 *
 * <p>Each source's answers are kept apart. Turning a source on later asks it about the players it
 * has not answered for yet, and turning one off just leaves its answers out. The TAG column shows the
 * most serious tag any source has; the chat names every source that has one.
 *
 * <p>{@link TagCell} asks for a player's tag and shows it.
 */
public final class BlacklistTags {
    /** Shown for a player no source has anything on. */
    private static final String NO_TAG = ChatColor.GRAY + "-";

    /*
     * TagKind is the one scale for every source, most serious first, so tags of different sources
     * can be compared. Urchin's report types and Xadia's tag types are placed on it side by side.
     */
    private static final Map<UrchinReportType, Hit> URCHIN_LABELS = new EnumMap<>(UrchinReportType.class);
    private static final Map<String, Hit> XADIA_LABELS = new LinkedHashMap<>();

    private static final UrchinAPI URCHIN_API = new UrchinAPI();
    private static final XadiaAPI XADIA_API = new XadiaAPI();
    /** What each source answered, by normalized identity. */
    private static final Map<TagSource, ConcurrentMap<String, Answer>> ANSWERS = new ConcurrentHashMap<>();
    /** Every tag already written into the chat, so none is written twice in a session. */
    private static final Set<String> ANNOUNCED = ConcurrentHashMap.newKeySet();
    private static final Dispatcher DISPATCHER = new Dispatcher();

    static {
        for (TagSource source : TagSource.values()) {
            ANSWERS.put(source, new ConcurrentHashMap<>());
        }

        // Urchin's own short forms: CCC is confirmed, CC closet
        urchin(UrchinReportType.CONFIRMED_CHEATER, TagKind.CONFIRMED_CHEATER, ChatColor.DARK_PURPLE, "CCC", "Confirmed Cheater");
        urchin(UrchinReportType.BLATANT_CHEATER, TagKind.BLATANT_CHEATER, ChatColor.GOLD, "BC", "Blatant Cheater");
        urchin(UrchinReportType.CLOSET_CHEATER, TagKind.CLOSET_CHEATER, ChatColor.GOLD, "CC", "Closet Cheater");
        urchin(UrchinReportType.SNIPER, TagKind.SNIPER, ChatColor.DARK_RED, "S", "Sniper");
        urchin(UrchinReportType.POSSIBLE_SNIPER, TagKind.POSSIBLE_SNIPER, ChatColor.RED, "PS", "Possible Sniper");
        urchin(UrchinReportType.LEGIT_SNIPER, TagKind.LEGIT_SNIPER, ChatColor.RED, "LS", "Legit Sniper");
        urchin(UrchinReportType.CAUTION, TagKind.CAUTION, ChatColor.YELLOW, "C", "Caution");
        // Not a verdict: Urchin asks for replays so its staff can review the player
        urchin(UrchinReportType.REPLAYS_NEEDED, TagKind.CAUTION, ChatColor.GRAY, "RN", "Replays Needed");
        urchin(UrchinReportType.ACCOUNT, TagKind.ACCOUNT, ChatColor.DARK_AQUA, "A", "Account");
        urchin(UrchinReportType.INFO, TagKind.OTHER, ChatColor.DARK_GRAY, "I", "Info");

        // The types of xadia.club/docs; Risky's key is "risky" there
        xadia("hacker", TagKind.BLATANT_CHEATER, ChatColor.RED, "H", "Hacker");
        xadia("risky", TagKind.CLOSET_CHEATER, ChatColor.GOLD, "R", "Risky");
        // Mellow's name for Risky, kept in case older answers still use it
        xadia("possibly_cheating", TagKind.CLOSET_CHEATER, ChatColor.GOLD, "R", "Risky");
        xadia("sniper", TagKind.SNIPER, ChatColor.DARK_RED, "S", "Sniper");
        xadia("legit_sniper", TagKind.LEGIT_SNIPER, ChatColor.DARK_AQUA, "LS", "Legit Sniper");
        xadia("caution", TagKind.CAUTION, ChatColor.YELLOW, "C", "Caution");
        xadia("alt", TagKind.ACCOUNT, ChatColor.LIGHT_PURPLE, "A", "Alt");
    }

    private BlacklistTags() {
    }

    private static void urchin(UrchinReportType type, TagKind kind, ChatColor color, String column, String chat) {
        URCHIN_LABELS.put(type, new Hit(TagSource.URCHIN, kind, bold(color, column), bold(color, chat), "", ""));
    }

    private static void xadia(String type, TagKind kind, ChatColor color, String column, String chat) {
        XADIA_LABELS.put(type, new Hit(TagSource.XADIA, kind, bold(color, column), bold(color, chat), "", ""));
    }

    private static String bold(ChatColor color, String text) {
        return color.toString() + ChatColor.BOLD + text;
    }

    /** Whether any tag source is turned on and has a key: only then is there a TAG column to fill. */
    public static boolean anyActive() {
        return !ModConfig.getInstance().getActiveTagSources().isEmpty();
    }

    /** The tag of a player every active source already answered for this session, or null. */
    public static Tag cached(String identity) {
        String normalized = normalize(identity);
        List<TagSource> active = ModConfig.getInstance().getActiveTagSources();
        if (normalized == null || active.isEmpty()) {
            return null;
        }

        Tag tag = combine(normalized, active, answersFor(normalized, active));
        return tag.isComplete() ? tag : null;
    }

    /** What the active sources have on a player so far: the most serious tag of each. */
    public static Set<TagKind> kindsOf(String identity) {
        String normalized = normalize(identity);
        if (normalized == null) {
            return EnumSet.noneOf(TagKind.class);
        }
        return kinds(answersFor(normalized, ModConfig.getInstance().getActiveTagSources()));
    }

    /** The most serious tag the active sources have on a player so far, spelled out and in plain text; null for none. */
    public static String nameOf(String identity) {
        String normalized = normalize(identity);
        if (normalized == null) {
            return null;
        }

        List<TagSource> active = ModConfig.getInstance().getActiveTagSources();
        Hit worst = worst(combine(normalized, active, answersFor(normalized, active)).hits);
        return worst == null ? null : ChatColor.stripColor(worst.chatLabel);
    }

    /** Every tag the active sources have on a player so far, with its source and reason, in plain text; empty for none. */
    public static String describe(String identity) {
        String normalized = normalize(identity);
        if (normalized == null) {
            return "";
        }

        List<TagSource> active = ModConfig.getInstance().getActiveTagSources();
        return describe(combine(normalized, active, answersFor(normalized, active)).hits);
    }

    static String describe(List<Hit> hits) {
        List<String> tags = new ArrayList<>();
        for (Hit hit : hits) {
            tags.add(ChatColor.stripColor(hit.chatLabel) + " (" + hit.source.getDisplayName()
                    + (hit.reason.isEmpty() ? "" : ": " + ChatColor.stripColor(hit.reason)) + ")");
        }
        return String.join(", ", tags);
    }

    static Set<TagKind> kinds(Map<TagSource, Answer> answers) {
        Set<TagKind> kinds = EnumSet.noneOf(TagKind.class);
        for (Answer answer : answers.values()) {
            if (answer.hit != null) {
                kinds.add(answer.hit.kind);
            }
        }
        return kinds;
    }

    /**
     * Asks the active sources about one player. Requests made in the same moment share one API call
     * per source; the callback runs on a worker thread and is handed a {@link Tag#isPending()
     * pending} tag when no source answered.
     */
    public static void lookUp(String identity, Consumer<Tag> callback) {
        if (identity == null || callback == null) {
            return;
        }
        DISPATCHER.enqueue(identity, callback);
    }

    /** Drops what a source answered, e.g. because it is now asked with another key or setting. */
    public static void forget(TagSource source) {
        // A new map rather than an emptied one: a lookup still out keeps writing into the old one
        ANSWERS.put(source, new ConcurrentHashMap<>());
    }

    static ConcurrentMap<String, Answer> answersOf(TagSource source) {
        return ANSWERS.get(source);
    }

    /** Writes every new tag of a player into the chat, once per tag however often it is handed in. */
    public static void announce(Tag tag, String playerName) {
        if (tag == null) {
            return;
        }

        List<Hit> fresh = new ArrayList<>();
        for (Hit hit : tag.hits) {
            if (ANNOUNCED.add(tag.identity + "|" + hit.source + "|" + hit.chatLabel + "|" + hit.reason)) {
                fresh.add(hit);
            }
        }
        if (fresh.isEmpty()) {
            return;
        }

        Handler.onClientThread(() -> {
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.thePlayer == null) {
                return;
            }

            for (Hit hit : fresh) {
                StringBuilder message = new StringBuilder()
                        .append(playerLabel(playerName)).append(ChatColor.YELLOW)
                        .append(" is tagged on ").append(hit.source.getDisplayName()).append("!").append(" \n")
                        .append(ChatColor.GRAY).append("- Tag: ").append(hit.chatLabel).append(" \n")
                        .append(ChatColor.GRAY).append("- Reason: ").append(ChatColor.WHITE)
                        .append(hit.reason.isEmpty() ? "Unknown" : hit.reason);
                if (!hit.addedOn.isEmpty()) {
                    message.append(" \n").append(ChatColor.GRAY).append("- Added on: ")
                            .append(ChatColor.WHITE).append(hit.addedOn);
                }
                OwnChat.show(message.append(ChatColor.RESET).toString());
            }
        });
    }

    /** Rank and name as the tab list knows the player, the bare name otherwise. */
    private static String playerLabel(String playerName) {
        TabStats tabStats = TabStats.getTabStats();
        StatWorld statWorld = tabStats == null ? null : tabStats.getStatWorld();
        HPlayer player = statWorld == null ? null : statWorld.getPlayerByName(playerName);
        if (player != null) {
            return player.getRankedName();
        }

        if (playerName == null || playerName.trim().isEmpty()) {
            return ChatColor.WHITE + "Unknown player";
        }

        return ChatColor.WHITE + playerName;
    }

    private static Map<TagSource, Answer> answersFor(String normalized, List<TagSource> sources) {
        Map<TagSource, Answer> answers = new EnumMap<>(TagSource.class);
        for (TagSource source : sources) {
            Answer answer = answersOf(source).get(normalized);
            if (answer != null) {
                answers.put(source, answer);
            }
        }
        return answers;
    }

    /**
     * Puts the answers of the active sources together. Pending while none of them answered;
     * complete once all of them did. The column shows the most serious tag, the first source's on
     * a tie.
     */
    static Tag combine(String identity, List<TagSource> active, Map<TagSource, Answer> answers) {
        List<Hit> hits = new ArrayList<>();
        int answered = 0;
        for (TagSource source : active) {
            Answer answer = answers.get(source);
            if (answer == null) {
                continue;
            }
            answered++;
            if (answer.hit != null) {
                hits.add(answer.hit);
            }
        }

        if (answered == 0) {
            return pendingTag(identity);
        }

        Hit best = worst(hits);
        return new Tag(identity, best == null ? NO_TAG : best.columnLabel, hits, false, answered == active.size());
    }

    /** The first one on a tie, null for none. */
    private static Hit worst(List<Hit> hits) {
        Hit worst = null;
        for (Hit hit : hits) {
            if (worst == null || hit.kind.isWorseThan(worst.kind)) {
                worst = hit;
            }
        }
        return worst;
    }

    private static Tag pendingTag(String identity) {
        return new Tag(identity, "", Collections.emptyList(), true, false);
    }

    /** The most serious of a player's Urchin reports, or null for none. */
    static Hit urchinHit(List<UrchinReport> reports) {
        Hit best = null;
        UrchinReport bestReport = null;
        for (UrchinReport report : reports) {
            Hit label = report == null ? null : URCHIN_LABELS.get(report.getType());
            if (label != null && (best == null || label.kind.isWorseThan(best.kind))) {
                best = label;
                bestReport = report;
            }
        }
        return best == null ? null : best.with(bestReport.getReason().trim(), formatDate(bestReport.getAddedOn()));
    }

    /** The most serious of a player's Xadia tags, or null for none. */
    static Hit xadiaHit(List<XadiaTag> tags) {
        Hit best = null;
        XadiaTag bestTag = null;
        for (XadiaTag tag : tags) {
            Hit label = XADIA_LABELS.get(tag.getType());
            if (label == null) {
                // A type added after this was written: shown under Xadia's own name for it
                String name = tag.getLabel() == null || tag.getLabel().trim().isEmpty() ? tag.getType() : tag.getLabel().trim();
                String shortName = name.length() <= 2 ? name : name.substring(0, 2);
                label = new Hit(TagSource.XADIA, TagKind.OTHER, bold(ChatColor.LIGHT_PURPLE, shortName.toUpperCase(Locale.ROOT)),
                        bold(ChatColor.LIGHT_PURPLE, name), "", "");
            }
            if (best == null || label.kind.isWorseThan(best.kind)) {
                best = label;
                bestTag = tag;
            }
        }
        if (best == null) {
            return null;
        }

        String reason = bestTag.getReason() == null ? "" : bestTag.getReason().trim();
        Hit hit = best.with(reason, "");
        if (Boolean.FALSE.equals(bestTag.getVerified())) {
            hit = new Hit(hit.source, hit.kind, hit.columnLabel,
                    hit.chatLabel + ChatColor.RESET + ChatColor.YELLOW + " [Unverified]", hit.reason, hit.addedOn);
        }
        return hit;
    }

    /** Asks one source about the players it has not answered for, and keeps what it says. */
    private static void ask(TagSource source, List<String> identities) {
        // Taken before the key is read, so an answer to an old key can only end up in a forgotten map
        ConcurrentMap<String, Answer> answers = answersOf(source);
        List<String> missing = new ArrayList<>();
        for (String identity : identities) {
            if (!answers.containsKey(identity)) {
                missing.add(identity);
            }
        }
        if (missing.isEmpty()) {
            return;
        }

        ModConfig cfg = ModConfig.getInstance();
        String key = cfg.getTagSourceKey(source).trim();
        try {
            if (source == TagSource.URCHIN) {
                for (Map.Entry<String, List<UrchinReport>> entry : URCHIN_API.fetchPlayerReports(key, missing).entrySet()) {
                    String identity = normalize(entry.getKey());
                    if (identity != null) {
                        answers.put(identity, new Answer(urchinHit(entry.getValue())));
                    }
                }
            } else {
                for (Map.Entry<String, List<XadiaTag>> entry : XADIA_API.fetchTags(key, missing, cfg.isXadiaVerifiedOnly()).entrySet()) {
                    String identity = normalize(entry.getKey());
                    if (identity != null) {
                        answers.put(identity, new Answer(xadiaHit(entry.getValue())));
                    }
                }
            }
        } catch (ApiRequestException | BadJsonException ex) {
            // No answer is kept, so these players are asked again on the next lookup
            Log.warn(source.getDisplayName() + " lookup failed: " + ex.getMessage());
        } catch (RuntimeException ex) {
            Log.warn(source.getDisplayName() + " lookup failed", ex);
        }
    }

    /** The date of an ISO timestamp, without the time of day. */
    private static String formatDate(String raw) {
        String trimmed = raw == null ? "" : raw.trim();
        int tIndex = trimmed.indexOf('T');
        return tIndex > 0 ? trimmed.substring(0, tIndex) : trimmed;
    }

    /** Both sources are asked by compact UUID; case and dashes do not tell players apart. */
    static String normalize(String value) {
        if (value == null) {
            return null;
        }
        String trimmed = value.trim().replace("-", "").toLowerCase(Locale.ROOT);
        return trimmed.isEmpty() ? null : trimmed;
    }

    /**
     * Batches lookups so requests made in the same moment share one API call per source.
     */
    private static final class Dispatcher {
        // Small delay to accumulate simultaneous requests without feeling slow.
        private static final long BATCH_DEBOUNCE_MS = 125L;

        private final Object lock = new Object();
        private final LinkedHashMap<String, List<Consumer<Tag>>> pendingLookups = new LinkedHashMap<>();
        private boolean draining;

        void enqueue(String identity, Consumer<Tag> callback) {
            String normalized = normalize(identity);
            if (normalized == null) {
                return;
            }

            synchronized (lock) {
                pendingLookups.computeIfAbsent(normalized, key -> new ArrayList<>()).add(callback);
                if (!draining) {
                    draining = true;
                    Handler.asExecutor(this::processLoop);
                }
            }
        }

        private void processLoop() {
            boolean finished = false;
            try {
                while (true) {
                    delay(BATCH_DEBOUNCE_MS);
                    Map<String, List<Consumer<Tag>>> batch = pollBatch();
                    if (!batch.isEmpty()) {
                        dispatch(batch);
                    }
                    synchronized (lock) {
                        if (pendingLookups.isEmpty()) {
                            draining = false;
                            finished = true;
                            return;
                        }
                    }
                }
            } finally {
                if (!finished) {
                    /*
                     * The loop died on an exception. Left set, draining would make every later
                     * enqueue wait for a loop that no longer exists.
                     */
                    synchronized (lock) {
                        draining = !pendingLookups.isEmpty();
                        if (draining) {
                            Handler.asExecutor(this::processLoop);
                        }
                    }
                }
            }
        }

        private Map<String, List<Consumer<Tag>>> pollBatch() {
            synchronized (lock) {
                if (pendingLookups.isEmpty()) {
                    return Collections.emptyMap();
                }

                Map<String, List<Consumer<Tag>>> batch = new LinkedHashMap<>();
                Iterator<Map.Entry<String, List<Consumer<Tag>>>> iterator = pendingLookups.entrySet().iterator();
                while (iterator.hasNext()) {
                    Map.Entry<String, List<Consumer<Tag>>> entry = iterator.next();
                    batch.put(entry.getKey(), new ArrayList<>(entry.getValue()));
                    iterator.remove();
                }
                return batch;
            }
        }

        private void dispatch(Map<String, List<Consumer<Tag>>> batch) {
            List<String> identities = new ArrayList<>(batch.keySet());
            List<TagSource> active = ModConfig.getInstance().getActiveTagSources();
            for (TagSource source : active) {
                ask(source, identities);
            }

            for (Map.Entry<String, List<Consumer<Tag>>> request : batch.entrySet()) {
                Tag tag;
                try {
                    tag = combine(request.getKey(), active, answersFor(request.getKey(), active));
                } catch (RuntimeException ex) {
                    // Every callback still has to hear back, or its player never asks again
                    Log.warn("Tag lookup failed", ex);
                    tag = pendingTag(request.getKey());
                }
                for (Consumer<Tag> callback : request.getValue()) {
                    try {
                        callback.accept(tag);
                    } catch (RuntimeException ignored) {
                        // Avoid breaking the dispatcher if a callback misbehaves.
                    }
                }
            }
        }

        private void delay(long millis) {
            try {
                Thread.sleep(millis);
            } catch (InterruptedException ex) {
                Thread.currentThread().interrupt();
            }
        }
    }

    /** What one source answered for one player: its most serious tag, or none (null). */
    static final class Answer {
        final Hit hit;

        Answer(Hit hit) {
            this.hit = hit;
        }
    }

    /** One source's tag on a player, as it is displayed. */
    static final class Hit {
        final TagSource source;
        final TagKind kind;
        final String columnLabel;
        final String chatLabel;
        final String reason;
        final String addedOn;

        Hit(TagSource source, TagKind kind, String columnLabel, String chatLabel, String reason, String addedOn) {
            this.source = source;
            this.kind = kind;
            this.columnLabel = columnLabel;
            this.chatLabel = chatLabel;
            this.reason = reason;
            this.addedOn = addedOn;
        }

        Hit with(String reason, String addedOn) {
            return new Hit(this.source, this.kind, this.columnLabel, this.chatLabel, reason, addedOn);
        }
    }

    /** What the active sources said about one player, in the form it is displayed. */
    public static final class Tag {
        private final String identity;
        private final String displayValue;
        private final List<Hit> hits;
        private final boolean pending;
        private final boolean complete;

        private Tag(String identity, String displayValue, List<Hit> hits, boolean pending, boolean complete) {
            this.identity = identity;
            this.displayValue = displayValue;
            this.hits = hits;
            this.pending = pending;
            this.complete = complete;
        }

        /** True when no source gave an answer, as opposed to answering "no tags". */
        public boolean isPending() {
            return this.pending;
        }

        /** True once every active source answered; until then a later lookup asks the rest. */
        public boolean isComplete() {
            return this.complete;
        }

        /** What goes into the TAG column, colour codes included. */
        public String getDisplayValue() {
            return this.displayValue;
        }
    }
}
