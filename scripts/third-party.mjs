// Writes THIRD_PARTY.md from bundled-plugins/ and build/licenses.json (made by scripts/licenses.mjs).
import { readFileSync, writeFileSync } from 'node:fs';
const plugins = [
  ['ProtocolLib', '5.5.0-SNAPSHOT-974db12', 'GPL-2.0-or-later', 'https://github.com/dmulloy2/ProtocolLib'],
  ['packetevents', '2.14.0', 'GPL-3.0', 'https://github.com/retrooper/packetevents'],
  ['PlaceholderAPI', '2.12.3', 'GPL-3.0', 'https://github.com/PlaceholderAPI/PlaceholderAPI'],
  ['Vault', '1.7.3-b131', 'LGPL-3.0', 'https://github.com/MilkBowl/Vault'],
  ['CommandAPI', '12.1.0', 'MIT', 'https://github.com/CommandAPI/CommandAPI'],
  ['nightcore', '2.16.7', 'GPL-3.0', 'https://github.com/nulli0n/nightcore-spigot'],
  ['zSchedulers', '1.0.9', 'GPL-3.0', 'https://github.com/Maxlego08/zSchedulers'],
  ['ViaVersion', '5.12.3', 'GPL-3.0', 'https://github.com/ViaVersion/ViaVersion'],
  ['ViaBackwards', '5.12.3', 'GPL-3.0', 'https://github.com/ViaVersion/ViaBackwards'],
  ['NBTAPI', '2.16.2', 'MIT', 'https://github.com/tr7zw/Item-NBT-API'],
  ['BKCommonLib', '2.0.6', 'MIT', 'https://github.com/bergerhealer/BKCommonLib']];
const fix = r => {
  if (r.id.includes('artillexstudios')) return { ...r, licence: 'MIT', url: 'https://github.com/Artillex-Studios/AxAPI' };
  if (r.id.startsWith('me.lucko:adventure')) return { ...r, licence: 'MIT', url: 'https://github.com/PaperMC/adventure-platform' };
  if (r.id.startsWith('org.yaml:snakeyaml')) return { ...r, url: 'https://bitbucket.org/snakeyaml/snakeyaml/src' };
  return r;
};
const libs = JSON.parse(readFileSync('build/licenses.json', 'utf8')).map(fix);
const missing = libs.filter(r => !r.licence); if (missing.length) throw new Error('no licence: ' + missing.map(r => r.id));
const url = r => r.url?.startsWith('http') ? r.url : `https://central.sonatype.com/artifact/${r.id.replace(':', '/')}/${r.v}`;
writeFileSync('THIRD_PARTY.md', `# Third-party software in CookiePaper

The CookiePaper jar contains the unmodified programs below. Each one keeps its own licence and belongs to its authors, who are not connected to CookiePaper. The licence texts are in [\`licenses/\`](licenses), and in the jar under \`cookiepaper/licenses/\`. The source code of each program is at the linked page, under the listed version.

The server itself is built from [Paper](https://github.com/PaperMC/Paper) and [Leaf](https://github.com/Winds-Studio/Leaf), see [LICENSE.md](LICENSE.md). The jar does not contain Minecraft: the first start downloads it from Mojang.

If you cannot get the source of a listed version from its project page, open an issue and we will provide it.

## Library plugins

| Plugin | Version | Licence | Source |
|---|---|---|---|
${plugins.map(p => `| ${p[0]} | ${p[1]} | ${p[2]} | ${p[3]} |`).join('\n')}

## Maven libraries

| Library | Version | Licence | Project |
|---|---|---|---|
${libs.map(r => `| ${r.id} | ${r.v} | ${r.licence} | ${url(r)} |`).join('\n')}
`);
console.log(libs.length, 'libraries');
