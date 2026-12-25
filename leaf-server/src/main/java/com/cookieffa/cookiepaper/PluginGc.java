package com.cookieffa.cookiepaper;

import com.mojang.logging.LogUtils;
import java.io.File;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.bukkit.configuration.file.YamlConfiguration;
import org.slf4j.Logger;

/**
 * Plugin calls to System.gc() end up here (see Commodore). Such a call stops the whole server for a full collection, and
 * FastAsyncWorldEdit makes one after every collection once its max-memory-percent is reached, which freezes the server
 * for good. Java collects by itself when it has to, and the call is only a hint, so it is ignored.
 */
public final class PluginGc {

    private static final Logger LOGGER = LogUtils.getClassLogger();
    private static final boolean ALLOWED = YamlConfiguration.loadConfiguration(new File("config", "cookiepaper.yml")).getBoolean("allow-plugin-gc-calls", false);
    private static final Set<String> REPORTED = ConcurrentHashMap.newKeySet();

    private PluginGc() {
    }

    /** Replaces System.gc(). */
    public static void gc() {
        if (ALLOWED) {
            System.gc();
            return;
        }
        final String caller = StackWalker.getInstance().walk(frames -> frames.map(StackWalker.StackFrame::getClassName)
            .filter(name -> !name.equals(PluginGc.class.getName())).findFirst().orElse("?"));
        if (REPORTED.add(caller)) {
            LOGGER.info("Ignored a full garbage collection requested by {}: it would freeze the server. Set allow-plugin-gc-calls: true in config/cookiepaper.yml to allow it.", caller);
        }
    }

    /** Replaces Runtime#gc(). */
    public static void gc(final Runtime runtime) {
        gc();
    }
}
