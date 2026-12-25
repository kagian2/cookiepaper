package com.cookieffa.cookiepaper;

import com.mojang.logging.LogUtils;
import io.papermc.paper.configuration.GlobalConfiguration;
import java.io.File;
import java.util.List;
import java.util.Locale;
import java.util.function.BiConsumer;
import org.bukkit.configuration.file.YamlConfiguration;
import org.slf4j.Logger;

/**
 * The "vanilla" section of config/cookiepaper.yml: vanilla mechanics that Paper turns off or hides, each as one clear option.
 * The values are laid over paper-global.yml in memory; that file itself is never changed.
 */
public final class VanillaOptions {

    private static final Logger LOGGER = LogUtils.getClassLogger();
    private static final String SECTION = "vanilla";

    private record Option(String key, String def, BiConsumer<GlobalConfiguration.UnsupportedSettings, Boolean> setter, String comment) {
    }

    private static final List<Option> OPTIONS = List.of(
        new Option("attribute-swapping", "true", (s, on) -> s.updateEquipmentOnPlayerActions = !on,
            "Switching the held item and hitting in the same tick uses the attributes of the item held before."),
        new Option("shield-stunning", "true", (s, on) -> s.skipVanillaDamageTickWhenShieldBlocked = on,
            "A hit right after an axe disabled a shield lands in full, with knockback. false = plain vanilla: damage without knockback."),
        new Option("tnt-duplication", "paper", (s, on) -> s.allowPistonDuplication = on,
            "TNT duplicators. Also allows carpet and rail duplication."),
        new Option("sand-duplication", "paper", (s, on) -> s.allowUnsafeEndPortalTeleportation = on,
            "Duplicating sand and other falling blocks with end portals."),
        new Option("tripwire-duplication", "paper", (s, on) -> s.skipTripwireHookPlacementValidation = on,
            "Duplicating tripwire hooks and string."),
        new Option("headless-pistons", "paper", (s, on) -> s.allowHeadlessPistons = on,
            "Creating headless pistons."),
        new Option("break-permanent-blocks", "paper", (s, on) -> s.allowPermanentBlockBreakExploits = on,
            "Breaking bedrock and end portal frames with glitches."));

    private VanillaOptions() {
    }

    /** @return whether something was added, so the file has to be saved */
    static boolean addDefaults(final YamlConfiguration config) {
        boolean added = false;
        for (final Option option : OPTIONS) {
            final String path = SECTION + "." + option.key();
            if (!config.isSet(path)) {
                config.set(path, option.def().equals("paper") ? option.def() : Boolean.valueOf(option.def()));
                config.setComments(path, List.of(option.comment()));
                added = true;
            }
        }
        if (added) {
            config.setComments(SECTION, List.of(
                "Vanilla mechanics that Paper turns off. true = works, false = does not,",
                "paper = use the value from unsupported-settings in paper-global.yml."));
        }
        return added;
    }

    /** Called every time paper-global.yml was loaded or reloaded. */
    public static void apply(final GlobalConfiguration configuration) {
        final File file = BundledPlugins.CONFIG.toFile();
        final YamlConfiguration config = file.exists() ? YamlConfiguration.loadConfiguration(file) : new YamlConfiguration();
        for (final Option option : OPTIONS) {
            final String value = String.valueOf(config.get(SECTION + "." + option.key(), option.def())).toLowerCase(Locale.ROOT);
            switch (value) {
                case "true", "false" -> option.setter().accept(configuration.unsupportedSettings, value.equals("true"));
                case "paper" -> {
                }
                default -> LOGGER.warn("config/cookiepaper.yml: {}.{} must be true, false or paper, not '{}'. Using the value from paper-global.yml.", SECTION, option.key(), value);
            }
        }
    }
}
