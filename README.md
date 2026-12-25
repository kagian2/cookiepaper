# CookiePaper

A Minecraft server for small hosts. It runs Paper, Spigot and Bukkit plugins, and it has the library plugins many of them need already inside. For Minecraft 26.3, on Java 25 or newer.

Website and measurements: https://cookiepaper.vercel.app

CookiePaper is a fork of [Leaf](https://github.com/Winds-Studio/Leaf), which is a fork of [Paper](https://github.com/PaperMC/Paper). It is not made or supported by either project. Please report problems [here](https://github.com/kagian2/cookiepaper/issues), not to them.

## Install

1. Make a full backup of your server.
2. Download `cookiepaper.jar` from the [latest release](https://github.com/kagian2/cookiepaper/releases/latest).
3. Put it in your server folder in place of the old server jar. With your own computer or VPS, use `start.sh` or `start.bat` from the same release.
4. Start the server. The first start takes longer, because it downloads Minecraft from Mojang.

When an older world has to be converted, the server says so and waits 30 seconds before it starts. A converted world can't go back, so keep the backup.

Existing servers keep their old settings. To get the CookiePaper defaults, delete `config/leaf-global.yml` before the first start.

## What is different from Paper

- Less work on the main thread: sleeping block entities, cheaper random ticks, fewer needless movement packets and faster chunk saving.
- Less memory: smaller chunk, block and item data in the server itself.
- Faster world generation that creates the same terrain as Paper.
- Built-in library plugins: ProtocolLib, packetevents, PlaceholderAPI, Vault, CommandAPI, nightcore, zSchedulers, ViaVersion, ViaBackwards, NBTAPI and BKCommonLib. They load only when a plugin needs them, except zSchedulers, ViaVersion and ViaBackwards, which always load. A copy in your `plugins` folder is used instead of the built-in one.
- About 160 common Maven libraries are inside too, so plugins don't have to download them.
- Attribute swapping and shield stunning work.

## Settings

`config/cookiepaper.yml`:

| Option | Default | Meaning |
|---|---|---|
| `offline-libraries` | `true` | Give plugins the Maven libraries inside the jar |
| `vanilla.attribute-swapping` | `true` | Switching the held item and hitting in the same tick uses the attributes of the item held before |
| `vanilla.shield-stunning` | `true` | A hit right after an axe disabled a shield lands in full. `false` is plain vanilla: damage without knockback |
| `vanilla.tnt-duplication` | `paper` | TNT duplicators, also carpets and rails |
| `vanilla.sand-duplication` | `paper` | Falling block duplication with end portals |
| `vanilla.tripwire-duplication` | `paper` | Tripwire hook and string duplication |
| `vanilla.headless-pistons` | `paper` | Headless pistons |
| `vanilla.break-permanent-blocks` | `paper` | Breaking bedrock and end portal frames |
| `library-plugins.<name>` | varies | `auto`, `required`, `always` or `off` |

`paper` means that the value in `config/paper-global.yml` is used.

## Build it yourself

You need Git and JDK 25. Clone the repository with Git, because the build reads the commit. On Windows use a short folder path and run `git config --global core.longpaths true` first.

1. Put the plugins listed in [THIRD_PARTY.md](THIRD_PARTY.md) into `bundled-plugins/` as `<name>.jar`, using the names in `bundled-plugins/index.txt`. You can also take them out of a release jar, from `cookiepaper/plugins/`.
2. Fill `bundled-libraries/files/` as described in its [README](bundled-libraries/README.md), or take the files out of a release jar, from `cookiepaper/libraries/`.
3. Run:

```bash
./gradlew applyAllPatches
BUILD_NUMBER=1 ./gradlew :leaf-server:createPaperclipJar
```

The jar is in `leaf-server/build/libs`. Share only the `paperclip` jar. The `bundler` jar contains Minecraft itself, which may not be shared.

## Licence and credits

See [LICENSE.md](LICENSE.md) and [THIRD_PARTY.md](THIRD_PARTY.md). Thank you to the authors of Paper, Leaf, Gale, Pufferfish, Purpur, Moonrise, Lithium, C2ME and all projects named in the patch headers.

Minecraft is a trademark of Mojang AB. CookiePaper is not connected to Mojang or Microsoft.
