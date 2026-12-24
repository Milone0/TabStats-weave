package tabstats.config;

import java.io.File;
import java.lang.reflect.Field;

/** Puts a config of its own in place of the one there is, which belongs to the machine the tests run on. */
public final class TestConfig implements AutoCloseable {
    private final ModConfig before;

    public TestConfig(File file) {
        this.before = swap(null);
        ModConfig config = new ModConfig(file);
        config.init();
        swap(config);
    }

    @Override
    public void close() {
        swap(this.before);
    }

    private static ModConfig swap(ModConfig config) {
        try {
            Field instance = ModConfig.class.getDeclaredField("instance");
            instance.setAccessible(true);
            ModConfig before = (ModConfig) instance.get(null);
            instance.set(null, config);
            return before;
        } catch (ReflectiveOperationException ex) {
            throw new AssertionError(ex);
        }
    }
}
