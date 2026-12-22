package tabstats.gui;

import net.minecraft.client.gui.GuiScreen;
import tabstats.playerapi.api.KeyCheck;
import tabstats.util.ChatColor;
import tabstats.util.Handler;

/**
 * The settings of a source that needs a key. Saving checks the key with the source. Turning the
 * source on and off is done in the source list; only when the list sent here to turn the source on
 * ({@code turnOnWhenValid}) does a key the source accepts turn it on as well. A key the source
 * rejects, or a cleared one, turns it off.
 */
abstract class CheckedKeyGui extends AbstractApiKeyGui {
    private final boolean turnOnWhenValid;
    /** What became of the last Save or Clear on this screen; null until there was one. */
    private String status;
    /** Counts checks, so the answer to an older one cannot overwrite a newer one. */
    private int checkGeneration;

    protected CheckedKeyGui(GuiScreen parent, boolean turnOnWhenValid) {
        super(parent);
        this.turnOnWhenValid = turnOnWhenValid;
    }

    /** The source's name, e.g. "Urchin". */
    protected abstract String sourceName();

    /** Asks the source about a key. Blocks; called off the client thread. */
    protected abstract KeyCheck check(String key);

    protected abstract boolean isOn();

    protected abstract void turnOn();

    protected abstract void turnOff();

    /** The line shown while the source is on, e.g. "Urchin tags are on". */
    protected abstract String onText();

    /** The stored key, trimmed. */
    protected abstract String storedKey();

    @Override
    protected String getScreenTitle() {
        return sourceName();
    }

    @Override
    protected String saveLabel() {
        return this.turnOnWhenValid ? "Save & Turn On" : "Save";
    }

    @Override
    protected String statusLine() {
        if (this.status != null) {
            return this.status;
        }
        if (isOn()) {
            return ChatColor.GREEN + onText();
        }
        if (storedKey().isEmpty()) {
            return ChatColor.GRAY + "Enter your " + sourceName() + " API key";
        }
        return ChatColor.YELLOW + "Key saved - " + sourceName() + " is off";
    }

    @Override
    protected void afterSave(String key) {
        int generation = ++this.checkGeneration;
        if (key.isEmpty()) {
            PendingSwitches.cancel(sourceName());
            VerifiedKeys.reject(sourceName());
            if (isOn()) {
                turnOff();
            }
            this.status = ChatColor.GRAY + "No key - " + sourceName() + " is off";
            return;
        }

        this.status = ChatColor.GRAY + "Checking the key with " + sourceName() + "...";
        Object token = this.turnOnWhenValid ? PendingSwitches.begin(sourceName()) : null;
        Handler.asExecutor(() -> {
            KeyCheck result = KeyCheck.of(this::check, key);
            Handler.onClientThread(() -> {
                applyCheck(generation, key, result, PendingSwitches.settle(sourceName(), token));
                // Back in the list already: its buttons still show the check
                SourceListGui.refreshOpenList();
            });
        });
    }

    @Override
    protected void afterClear() {
        this.checkGeneration++;
        PendingSwitches.cancel(sourceName());
        VerifiedKeys.reject(sourceName());
        if (isOn()) {
            turnOff();
        }
        this.status = ChatColor.GRAY + "Key removed - " + sourceName() + " is off";
    }

    /** @param stillWanted whether the source is to be turned on, and was not turned off since */
    private void applyCheck(int generation, String key, KeyCheck result, boolean stillWanted) {
        // A later Save or Clear, or a key changed since, makes this answer moot
        if (generation != this.checkGeneration || !key.equals(storedKey())) {
            return;
        }

        switch (result) {
            case VALID:
                VerifiedKeys.accept(sourceName(), key);
                if (stillWanted && !isOn()) {
                    turnOn();
                }
                this.status = isOn()
                        ? ChatColor.GREEN + "Key works - " + onText()
                        : ChatColor.GREEN + "Key works" + ChatColor.GRAY + " - turn " + sourceName() + " on in the list";
                break;
            case INVALID:
                VerifiedKeys.reject(sourceName());
                if (isOn()) {
                    turnOff();
                }
                this.status = ChatColor.RED + sourceName() + " rejected this key - " + sourceName() + " is off";
                break;
            default:
                this.status = ChatColor.RED + "Could not reach " + sourceName() + " - try again in a moment";
                break;
        }
    }
}
