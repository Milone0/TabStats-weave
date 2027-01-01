package tabstats.agent;

import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.nio.file.StandardOpenOption;

/** {@code ~/.tabstats/agent.log}. The {@link Launcher} begins it anew with every start of the game. */
final class AgentLog {
    private AgentLog() {
    }

    static void info(String message) {
        write(message, null);
    }

    static synchronized void write(String message, Throwable cause) {
        StringWriter text = new StringWriter();
        text.append("[TabStats] ").append(message).append(System.lineSeparator());
        if (cause != null) {
            cause.printStackTrace(new PrintWriter(text, true));
        }
        System.out.print(text);
        try {
            Files.write(Paths.get(System.getProperty("user.home"), ".tabstats", "agent.log"),
                    text.toString().getBytes(StandardCharsets.UTF_8),
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
        } catch (IOException ignored) {
            // It stands in the output of the game at least
        }
    }
}
