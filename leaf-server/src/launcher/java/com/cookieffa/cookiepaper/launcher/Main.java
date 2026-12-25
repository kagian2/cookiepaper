package com.cookieffa.cookiepaper.launcher;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Main class of the CookiePaper jar. QuantumLeaper stops the very first start after writing config/leaf-loader.yml, to let
 * the owner read it. Writing that file first makes a new server start right away; every other setting keeps its default.
 */
public final class Main {

    public static void main(final String[] args) {
        final Path file = Path.of("config", "leaf-loader.yml");
        if (Files.notExists(file)) {
            try {
                Files.createDirectories(file.getParent());
                Files.writeString(file, "auto-update:\n  enabled: false\n");
            } catch (final IOException e) {
                System.err.println("Could not write " + file + ": " + e);
            }
        }
        cn.dreeam.leaper.Main.main(args);
    }
}
