package tabstats.recorder;

import tabstats.config.ModConfig;
import tabstats.util.ChatColor;
import tabstats.util.OwnChat;

import java.util.Arrays;
import java.util.Locale;

/**
 * {@code /ts record} and {@code /ts note}. Recording writes down private messages too, so it only starts once
 * the player was told what it does and confirmed that. Client thread.
 */
public final class RecordCommand {
    static final long CONFIRM_WITHIN_MS = 60_000L;

    /** When the warning was shown last, or 0 when there is nothing to confirm. */
    private static long warnedAt;

    private RecordCommand() {
    }

    /** What a command comes down to. */
    enum Step { USAGE, WARN, START, STOP, ALREADY_ON, NOT_ON }

    /** @param args the whole command, so what follows "record" is at 2 */
    public static void record(String[] args) {
        ModConfig config = ModConfig.getInstance();
        long now = System.currentTimeMillis();
        switch (step(args, config.isRecording(), warnedAt, now)) {
            case WARN:
                warnedAt = now;
                warn();
                return;
            case START:
                // The RecorderListener starts it and says so
                warnedAt = 0L;
                config.setRecording(true);
                config.save();
                return;
            case STOP:
                config.setRecording(false);
                config.save();
                OwnChat.tell(ChatColor.GRAY + "Recording stopped. The file is in " + ChatColor.WHITE + ".tabstats/recordings"
                        + ChatColor.GRAY + " in your user folder.");
                return;
            case ALREADY_ON:
                OwnChat.tell(ChatColor.GRAY + "Already recording. " + ChatColor.WHITE + "/ts record stop" + ChatColor.GRAY + " ends it.");
                return;
            case NOT_ON:
                OwnChat.tell(ChatColor.GRAY + "Nothing is being recorded.");
                return;
            default:
                OwnChat.tell(ChatColor.GRAY + "Recording is " + (config.isRecording() ? ChatColor.RED + "on" : ChatColor.WHITE + "off")
                        + ChatColor.GRAY + ". Use " + ChatColor.WHITE + "/ts record start" + ChatColor.GRAY + " or "
                        + ChatColor.WHITE + "/ts record stop");
        }
    }

    static Step step(String[] args, boolean recording, long warnedAt, long now) {
        switch (args.length > 2 ? args[2].toLowerCase(Locale.ROOT) : "") {
            case "start":
                return recording ? Step.ALREADY_ON : Step.WARN;
            case "confirm":
                if (recording) {
                    return Step.ALREADY_ON;
                }
                return warnedAt != 0L && now - warnedAt <= CONFIRM_WITHIN_MS ? Step.START : Step.WARN;
            case "stop":
                return recording ? Step.STOP : Step.NOT_ON;
            default:
                return Step.USAGE;
        }
    }

    private static void warn() {
        OwnChat.tell(ChatColor.RED + "Recording is for finding bugs. Please read this first:");
        line("It writes what happens on Hypixel to a file: the " + ChatColor.WHITE + "whole chat, private messages included"
                + ChatColor.GRAY + ", what you send, player names and positions, and what TabStats makes of it.");
        line("The file stays on your computer, in " + ChatColor.WHITE + ".tabstats/recordings" + ChatColor.GRAY
                + " in your user folder. TabStats never sends it anywhere. Think twice before you pass it on.");
        line("It goes on after a restart, up to " + Recorder.MAX_BYTES / (1024 * 1024) + " MB a file, until you type "
                + ChatColor.WHITE + "/ts record stop" + ChatColor.GRAY + ". Each time you join a server, the chat reminds you of it.");
        OwnChat.tell(ChatColor.YELLOW + "To start, type " + ChatColor.WHITE + "/ts record confirm"
                + ChatColor.YELLOW + " within a minute.");
    }

    private static void line(String text) {
        OwnChat.show(ChatColor.GRAY + " - " + text);
    }

    /** {@code /ts note the alert named the wrong team} - marks the moment in the recording. */
    public static void note(String[] args) {
        if (!Recorder.isOn()) {
            OwnChat.tell(ChatColor.GRAY + "Nothing is being recorded. Start with " + ChatColor.WHITE + "/ts record start");
            return;
        }
        Recorder.write("note", "text", String.join(" ", Arrays.copyOfRange(args, 2, Math.max(2, args.length))));
        OwnChat.tell(ChatColor.GRAY + "Noted.");
    }
}
