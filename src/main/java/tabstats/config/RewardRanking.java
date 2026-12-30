package tabstats.config;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** The kinds of daily reward, the most wanted first. Edited on the client thread, read from any. */
public final class RewardRanking {
    private final List<RewardKind> order = new ArrayList<>(Arrays.asList(RewardKind.values()));

    public synchronized List<RewardKind> getOrder() {
        return new ArrayList<>(this.order);
    }

    /** The place of a kind, 0 for the most wanted. One that is not known (null) comes after all others. */
    public synchronized int placeOf(RewardKind kind) {
        int place = this.order.indexOf(kind);
        return place < 0 ? this.order.size() : place;
    }

    /** Swaps the kind at {@code index} with the one above it. */
    public boolean moveUp(int index) {
        return swap(index, index - 1);
    }

    /** Swaps the kind at {@code index} with the one below it. */
    public boolean moveDown(int index) {
        return swap(index, index + 1);
    }

    private synchronized boolean swap(int from, int to) {
        if (from < 0 || to < 0 || from >= this.order.size() || to >= this.order.size()) {
            return false;
        }
        Collections.swap(this.order, from, to);
        return true;
    }

    public synchronized void resetToDefaults() {
        this.order.clear();
        this.order.addAll(Arrays.asList(RewardKind.values()));
    }

    synchronized List<String> toSerializable() {
        List<String> names = new ArrayList<>();
        for (RewardKind kind : this.order) {
            names.add(kind.name());
        }
        return names;
    }

    /** Kinds that are missing in the config, as after an update, come last. */
    synchronized void loadFrom(JsonArray stored) {
        this.order.clear();
        if (stored != null) {
            for (JsonElement element : stored) {
                RewardKind kind = element.isJsonPrimitive() ? RewardKind.fromConfig(element.getAsString()) : null;
                if (kind != null && !this.order.contains(kind)) {
                    this.order.add(kind);
                }
            }
        }
        for (RewardKind kind : RewardKind.values()) {
            if (!this.order.contains(kind)) {
                this.order.add(kind);
            }
        }
    }
}
