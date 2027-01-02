package tabstats.recorder;

import tabstats.config.ModConfig;
import tabstats.util.ChatColor;
import tabstats.util.OwnChat;

import java.util.Arrays;

/**
 * {@code /ts record} and {@code /ts note}. Recording writes down private messages too, so it only starts once
 * the player was told what it does and confirmed that. Client thread.
 */
public final class RecordCommand {
    static final long CONFIRM_WITHIN_MS = 60_000L;
    private static final String CONFIRM = "confirm";

    /** When the warning was shown last, or 0 when there is nothing to confirm. */
    private static long warnedAt;

    private RecordCommand() {
    }

    /** What {@code /ts record} comes down to. */
    enum Step { WARN, START, STOP, ALREADY_ON }

    /** @param args the whole command, so what follows "record" is at 2 */
    public static void record(String[] args) {
        ModConfig config = ModConfig.getInstance();
        long now = System.currentTimeMillis();
        Step step = step(args, config.isRecording(), warnedAt, now);
        warnedAt = step == Step.WARN ? now : 0L;
        switch (step) {
            case WARN:
                warn();
                return;
            case ALREADY_ON:
                OwnChat.tell(ChatColor.GRAY + "Already recording. " + ChatColor.WHITE + "/ts record" + ChatColor.GRAY + " stops it.");
                return;
            case START:
                // The RecorderListener starts it and says so
                config.setRecording(true);
                config.save();
                return;
            default:
                config.setRecording(false);
                config.save();
                OwnChat.tell(ChatColor.GRAY + "Recording stopped. The file is in " + ChatColor.WHITE + ".tabstats/recordings"
                        + ChatColor.GRAY + " in your user folder.");
        }
    }

    static Step step(String[] args, boolean recording, long warnedAt, long now) {
        boolean confirmed = args.length > 2 && CONFIRM.equalsIgnoreCase(args[2]);
        if (recording) {
            // Confirmed twice: that was not meant to stop it
            return confirmed ? Step.ALREADY_ON : Step.STOP;
        }
        return confirmed && warnedAt != 0L && now - warnedAt <= CONFIRM_WITHIN_MS ? Step.START : Step.WARN;
    }

    private static void warn() {
        OwnChat.tell(ChatColor.RED + "Recording is for finding bugs. Please read this first:");
        line("It writes what happens on Hypixel to a file: the " + ChatColor.WHITE + "whole chat, private messages included"
                + ChatColor.GRAY + ", what you send, player names and positions, and what TabStats makes of it.");
        line("The file stays on your computer, in " + ChatColor.WHITE + ".tabstats/recordings" + ChatColor.GRAY
                + " in your user folder. TabStats never sends it anywhere. Think twice before you pass it on.");
        line("It goes on after a restart, up to " + Recorder.MAX_BYTES / (1024 * 1024) + " MB a file, until you type "
                + ChatColor.WHITE + "/ts record" + ChatColor.GRAY + " again.");
        OwnChat.tell(ChatColor.YELLOW + "To start, type " + ChatColor.WHITE + "/ts record " + CONFIRM
                + ChatColor.YELLOW + " within a minute.");
    }

    private static void line(String text) {
        OwnChat.show(ChatColor.GRAY + " - " + text);
    }

    /** {@code /ts note the alert named the wrong team} - marks the moment in the recording. */
    public static void note(String[] args) {
        if (!Recorder.isOn()) {
            OwnChat.tell(ChatColor.GRAY + "Nothing is being recorded. Start with " + ChatColor.WHITE + "/ts record");
            return;
        }
        Recorder.write("note", "text", String.join(" ", Arrays.copyOfRange(args, 2, Math.max(2, args.length))));
        OwnChat.tell(ChatColor.GRAY + "Noted.");
    }
}
