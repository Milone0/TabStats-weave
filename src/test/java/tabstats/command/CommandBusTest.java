package tabstats.command;

import net.minecraft.network.play.client.C14PacketTabComplete;
import net.minecraft.util.BlockPos;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import tabstats.event.ChatEvent;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class CommandBusTest {
    private final List<String> runs = new ArrayList<>();
    private final CommandBus bus = new CommandBus();

    @BeforeEach
    void register() {
        this.bus.register(new Command("stats", "st") {
            @Override
            public void execute(String[] args) {
                CommandBusTest.this.runs.add(String.join("|", args));
            }

            @Override
            public String[] getSuggestions(String[] args, BlockPos targetPos) {
                return new String[]{args.length + ":" + args[args.length - 1]};
            }
        });
    }

    private boolean send(String message) {
        ChatEvent.Sent event = new ChatEvent.Sent(message);
        this.bus.onChatSent(event);
        return !event.isCancelled();
    }

    private List<String> tab(String text) {
        return this.bus.suggestionsFor(new C14PacketTabComplete(text));
    }

    @Test
    void ownCommandsRunAndDoNotReachTheServer() {
        assertFalse(send("/stats"));
        assertFalse(send(" /ST  Hans   fkdr "));
        assertEquals(Arrays.asList("stats", "ST|Hans|fkdr"), this.runs);
    }

    @Test
    void everythingElseGoesToTheServer() {
        for (String message : new String[]{"stats", "hi /stats", "/statsx", "/", "", " ", "/ stats"}) {
            assertTrue(send(message), message);
        }
        assertTrue(this.runs.isEmpty());
    }

    @Test
    void whatIsCancelledAlreadyDoesNotRun() {
        ChatEvent.Sent event = new ChatEvent.Sent("/stats");
        event.setCancelled(true);
        this.bus.onChatSent(event);
        assertTrue(this.runs.isEmpty());
    }

    @Test
    void tabOffersNamesAndThenWhatTheCommandHas() {
        assertEquals(Arrays.asList("/stats", "/st"), tab("/S"));
        assertEquals(Collections.singletonList("/stats"), tab("/sta"));
        assertEquals(Collections.singletonList("1:"), tab("/st "));
        assertEquals(Collections.singletonList("2:fk"), tab("/st Hans fk"));
        assertTrue(tab("st").isEmpty());
        assertTrue(tab("/other x").isEmpty());
    }

    @Test
    void theAnswerOfTheServerIsAddedSortedAndWithoutDoubles() {
        assertArrayEquals(new String[]{"/spawn", "/st", "/stats"},
                CommandBus.merge(Arrays.asList("/stats", "/st"), new String[]{"/spawn", "/st"}));
    }
}
