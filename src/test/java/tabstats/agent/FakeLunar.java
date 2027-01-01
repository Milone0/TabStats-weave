package tabstats.agent;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.nio.file.Files;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

/**
 * Stands in for Lunar in {@link AgentTest}: a class loader that looks into its own jars first and has a public
 * {@code addURL}, and that the game is loaded with. What is checked inside the game is in {@link Probe}.
 */
public final class FakeLunar {
    private FakeLunar() {
    }

    public static void main(String[] args) throws Exception {
        String classpath = System.getProperty("java.class.path");
        for (String entry : classpath.split(File.pathSeparator)) {
            // On Windows the path behind it has a colon too, but never the separator
            if (entry.startsWith("replace-update:")) {
                Files.write(Paths.get(entry.substring("replace-update:".length())), new byte[]{1});
            }
        }

        List<URL> urls = new ArrayList<>();
        urls.add(placeOf("net/minecraft/client/Minecraft.class"));
        urls.add(placeOf("tabstats/agent/Probe.class"));
        boolean withAddUrl = !classpath.startsWith("no-addurl");
        ClassLoader game = withAddUrl ? new GameLoader(urls) : new ClosedLoader(urls);

        Class.forName("net.minecraft.client.main.Main", false, game);
        boolean there;
        try {
            there = Class.forName("tabstats.event.GameHooks", false, game).getClassLoader() == game;
        } catch (ClassNotFoundException ex) {
            there = false;
        }
        if (!there) {
            Class.forName("net.minecraft.network.NetworkManager", true, game);
            System.out.println("PROBE NOT THERE");
            System.exit(0);
        }
        Class.forName("tabstats.agent.Probe", true, game).getMethod("run").invoke(null);
        System.out.println("PROBE OK");
        System.exit(0);
    }

    private static URL placeOf(String resource) throws Exception {
        String url = FakeLunar.class.getClassLoader().getResource(resource).toString();
        return url.startsWith("jar:")
                ? new URL(url.substring("jar:".length(), url.indexOf("!/")))
                : new URL(url.substring(0, url.length() - resource.length()));
    }

    private static class ClosedLoader extends URLClassLoader {
        ClosedLoader(List<URL> urls) {
            super(urls.toArray(new URL[0]), FakeLunar.class.getClassLoader());
        }

        @Override
        protected Class<?> loadClass(String name, boolean resolve) throws ClassNotFoundException {
            if (!name.startsWith("net.minecraft.") && !name.startsWith("tabstats.")) {
                return super.loadClass(name, resolve);
            }
            synchronized (getClassLoadingLock(name)) {
                Class<?> loaded = findLoadedClass(name);
                return loaded != null ? loaded : findClass(name);
            }
        }
    }

    public static final class GameLoader extends ClosedLoader {
        GameLoader(List<URL> urls) {
            super(urls);
        }

        @Override
        public void addURL(URL url) {
            super.addURL(url);
        }
    }
}
