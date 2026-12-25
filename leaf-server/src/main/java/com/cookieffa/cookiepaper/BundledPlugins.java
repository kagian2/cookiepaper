package com.cookieffa.cookiepaper;

import com.mojang.logging.LogUtils;
import io.papermc.paper.plugin.configuration.PluginMeta;
import io.papermc.paper.plugin.entrypoint.LaunchEntryPointHandler;
import io.papermc.paper.plugin.provider.configuration.PaperPluginMeta;
import io.papermc.paper.plugin.provider.source.PluginFlagProviderSource;
import io.papermc.paper.plugin.provider.type.PluginFileType;
import io.papermc.paper.plugin.util.EntrypointUtil;
import java.io.File;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.jar.JarFile;
import org.bukkit.configuration.file.YamlConfiguration;
import org.slf4j.Logger;

/**
 * Loads the library plugins built into the server jar (see bundled-plugins/index.txt).
 * A copy in the plugins folder always wins, and a library is only loaded when something needs it (see the modes there).
 */
public final class BundledPlugins {

    private static final Logger LOGGER = LogUtils.getClassLogger();
    private static final String RESOURCES = "cookiepaper/plugins/";
    private static final Path CACHE = Path.of("cache", "cookiepaper");
    static final Path CONFIG = Path.of("config", "cookiepaper.yml");

    /** @param provides other plugin names this library answers to, from the index, so its jar is only unpacked when needed */
    private record Library(String name, String mode, List<String> provides) {
    }

    private static Map<String, Library> libraries = Map.of();

    private BundledPlugins() {
    }

    /** Called before any plugin is read, because the loader of a Paper plugin already asks for its Maven libraries then. */
    public static void init() {
        try {
            if (readConfig()) {
                BuiltInLibraries.enable();
            }
        } catch (final Exception e) {
            LOGGER.error("Could not read the built-in library settings", e);
        }
    }

    /** Called after the plugins folder and the add-plugin flags were read. A problem here never stops the server. */
    public static void load() {
        try {
            register();
        } catch (final Exception e) {
            LOGGER.error("Could not load the built-in library plugins", e);
        }
    }

    private static void register() {
        final Set<String> installed = new HashSet<>();
        final Set<String> wanted = new HashSet<>();
        final Set<String> required = new HashSet<>();
        LaunchEntryPointHandler.INSTANCE.getStorage().values().forEach(storage ->
            storage.getRegisteredProviders().forEach(provider -> addNames(provider.getMeta(), installed, wanted, required)));

        final Map<String, Library> available = new LinkedHashMap<>(libraries);
        available.values().removeIf(library -> library.mode().equals("off"));

        // A library can need another library, so repeat until nothing new is picked.
        final List<Path> jars = new ArrayList<>();
        final Set<String> loaded = new TreeSet<>(String.CASE_INSENSITIVE_ORDER);
        boolean changed = true;
        while (changed) {
            changed = false;
            for (final Library library : List.copyOf(available.values())) {
                if (isIn(library, installed)) {
                    available.remove(library.name()); // the server owner's copy, or another plugin that provides it
                } else if (library.mode().equals("always") || isIn(library, library.mode().equals("required") ? required : wanted)) {
                    available.remove(library.name());
                    try {
                        final Path jar = extract(library.name());
                        final PluginMeta meta = readMeta(jar);
                        addNames(meta, installed, wanted, required);
                        jars.add(jar);
                        loaded.add(library.name() + " (" + meta.getVersion() + ")");
                        changed = true;
                    } catch (final Exception e) {
                        LOGGER.error("Could not load the built-in library plugin {}", library.name(), e);
                    }
                }
            }
        }
        if (!jars.isEmpty()) {
            LOGGER.info("Built-in library plugins: {}", String.join(", ", loaded));
            EntrypointUtil.registerProvidersFromSource(PluginFlagProviderSource.INSTANCE, jars);
        }
        if (!available.isEmpty()) {
            LOGGER.info("Built-in library plugins left out because nothing needs them: {}", String.join(", ", available.keySet()));
        }
    }

    /** Adds the names of a plugin, everything it can use (wanted), and what it cannot start without (required). */
    private static void addNames(final PluginMeta meta, final Set<String> installed, final Set<String> wanted, final Set<String> required) {
        installed.add(key(meta.getName()));
        meta.getProvidedPlugins().forEach(name -> installed.add(key(name)));
        meta.getPluginDependencies().forEach(name -> required.add(key(name)));
        meta.getPluginSoftDependencies().forEach(name -> wanted.add(key(name)));
        if (meta instanceof final PaperPluginMeta paper) {
            // The two lists above leave out bootstrap dependencies and those with join-classpath: false.
            for (final var dependencies : List.of(paper.getServerDependencies(), paper.getBootstrapDependencies())) {
                dependencies.forEach((name, dependency) -> (dependency.required() ? required : wanted).add(key(name)));
            }
        }
        wanted.addAll(required);
    }

    private static boolean isIn(final Library library, final Set<String> names) {
        return names.contains(key(library.name())) || library.provides().stream().anyMatch(name -> names.contains(key(name)));
    }

    private static String key(final String name) {
        return name.toLowerCase(Locale.ROOT);
    }

    /** Copies a jar out of the server jar. Rewritten whenever the copy on disk is not byte for byte the built-in one. */
    private static Path extract(final String name) throws IOException {
        final Path target = CACHE.resolve(name + ".jar");
        // Streamed, so a jar is never held in memory as a whole.
        if (Files.isRegularFile(target)) {
            try (InputStream in = openJar(name); InputStream copy = Files.newInputStream(target)) {
                if (sameContent(in, copy)) {
                    return target;
                }
            }
        }
        Files.createDirectories(CACHE);
        final Path temporary = CACHE.resolve(name + ".jar.tmp");
        try (InputStream in = openJar(name)) {
            Files.copy(in, temporary, StandardCopyOption.REPLACE_EXISTING);
        }
        Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        return target;
    }

    private static InputStream openJar(final String name) throws IOException {
        final InputStream in = BuiltInLibraries.open(RESOURCES + name + ".jar");
        if (in == null) {
            throw new IOException(name + ".jar is missing from the server jar");
        }
        return in;
    }

    private static boolean sameContent(final InputStream first, final InputStream second) throws IOException {
        final byte[] left = new byte[65536];
        final byte[] right = new byte[65536];
        while (true) {
            final int length = first.readNBytes(left, 0, left.length);
            if (length != second.readNBytes(right, 0, right.length) || !Arrays.equals(left, 0, length, right, 0, length)) {
                return false;
            }
            if (length < left.length) {
                return true;
            }
        }
    }

    private static PluginMeta readMeta(final Path jar) throws Exception {
        try (JarFile file = new JarFile(jar.toFile(), true, JarFile.OPEN_READ, JarFile.runtimeVersion())) {
            final PluginFileType<?, ?> type = PluginFileType.guessType(file);
            if (type == null) {
                throw new IOException(jar + " is not a plugin");
            }
            return type.getConfig(file);
        }
    }

    /** Default modes from the server jar, overridden by config/cookiepaper.yml (created with the defaults). Returns offline-libraries. */
    private static boolean readConfig() throws IOException {
        final Map<String, Library> result = new LinkedHashMap<>();
        try (InputStream in = BuiltInLibraries.open(RESOURCES + "index.txt")) {
            for (final String line : in == null ? new String[0] : new String(in.readAllBytes(), StandardCharsets.UTF_8).split("\\R")) {
                final int split = line.indexOf('=');
                if (split > 0 && !line.startsWith("#")) {
                    final List<String> value = List.of(line.substring(split + 1).trim().split("\\s+"));
                    final String name = line.substring(0, split).trim();
                    result.put(name, new Library(name, value.getFirst(), value.subList(1, value.size())));
                }
            }
        }
        final File file = CONFIG.toFile();
        final YamlConfiguration config = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        final Set<String> valid = Set.of("auto", "required", "always", "off");
        boolean save = !file.exists();
        if (!config.isSet("offline-libraries")) {
            config.set("offline-libraries", true);
            save = true;
        }
        save |= VanillaOptions.addDefaults(config);
        for (final Library library : List.copyOf(result.values())) {
            final String path = "library-plugins." + library.name();
            if (!config.isSet(path)) {
                config.set(path, library.mode());
                save = true;
            }
            // YAML reads a bare "off" as the boolean false.
            final String raw = String.valueOf(config.get(path)).toLowerCase(Locale.ROOT);
            final String mode = raw.equals("false") ? "off" : raw;
            if (valid.contains(mode)) {
                result.put(library.name(), new Library(library.name(), mode, library.provides()));
            } else {
                LOGGER.warn("config/cookiepaper.yml: {} must be auto, required, always or off, not '{}'. Using {}.", path, raw, library.mode());
            }
        }
        libraries = result;
        if (save) {
            config.options().setHeader(List.of(
                "CookiePaper settings.",
                "offline-libraries: give plugins the Maven libraries built into the server jar instead of letting them download those.",
                "library-plugins: library plugins built into the server jar.",
                "  auto = load when an installed plugin depends on it or can use it,",
                "  required = load only when an installed plugin cannot start without it,",
                "  always = load every time, off = never load.",
                "  A copy of the same plugin in the plugins folder is always used instead of the built-in one."));
            config.save(file);
        }
        return config.getBoolean("offline-libraries", true);
    }
}
