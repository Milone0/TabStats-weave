package tabstats.command;

import net.minecraft.util.BlockPos;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** A command of the mod, typed like one of the server but never sent there. See {@link CommandBus}. */
public abstract class Command {
    private final List<String> names;

    protected Command(String name, String... aliases) {
        List<String> names = new ArrayList<>();
        names.add(name);
        names.addAll(Arrays.asList(aliases));
        this.names = Collections.unmodifiableList(names);
    }

    public final String getName() {
        return this.names.get(0);
    }

    /** All it can be called by, without the slash. */
    public final List<String> getNames() {
        return this.names;
    }

    /** Whether the word behind the slash calls this command. */
    public boolean matches(String word) {
        return this.names.stream().anyMatch(word::equalsIgnoreCase);
    }

    /** @param args the words typed, beginning with the name of the command itself */
    public abstract void execute(String[] args);

    /**
     * What Tab can make of the last word.
     *
     * @param args the words behind the name of the command; the last one is empty after a space
     * @return null for nothing
     */
    public String[] getSuggestions(String[] args, BlockPos targetPos) {
        return null;
    }
}
