// Writes the library table of THIRD_PARTY.md: licence and project page of every built-in Maven library, read from its pom and parent poms.
// Usage: node scripts/licenses.mjs
import { readFileSync, writeFileSync, readdirSync, existsSync } from 'node:fs';
import { join } from 'node:path';
const root = 'bundled-libraries/files';
const walk = d => readdirSync(d, { withFileTypes: true }).flatMap(e => e.isDirectory() ? walk(join(d, e.name)) : [join(d, e.name)]);
const all = walk(root);
const tag = (xml, name) => xml?.match(new RegExp(`<${name}>\\s*([^<]*?)\\s*</${name}>`))?.[1];
const remote = new Map();
const readPom = async (g, a, v) => {
  const rel = `${g.replaceAll('.', '/')}/${a}/${v}/${a}-${v}.pom`;
  if (existsSync(join(root, rel))) return readFileSync(join(root, rel), 'utf8');
  if (!remote.has(rel)) remote.set(rel, fetch(`https://repo.maven.apache.org/maven2/${rel}`).then(r => r.ok ? r.text() : null).catch(() => null));
  return remote.get(rel);
};
const rows = [];
for (const jar of all.filter(f => f.endsWith('.jar'))) {
  const p = jar.replaceAll('\\', '/').slice(root.length + 1).split('/');
  const v = p.at(-2), a = p.at(-3), g = p.slice(0, -3).join('.');
  let xml = await readPom(g, a, v), licence, url;
  for (let depth = 0; xml && depth < 6; depth++) {
    const body = xml.replace(/<!--[\s\S]*?-->/g, '');
    const block = body.match(/<licenses>([\s\S]*?)<\/licenses>/)?.[1];
    const found = block && [...block.matchAll(/<license>([\s\S]*?)<\/license>/g)].map(m => tag(m[1], 'name') || tag(m[1], 'url')).filter(Boolean).join(' or ');
    licence ||= found;
    const parent = body.match(/<parent>([\s\S]*?)<\/parent>/)?.[1];
    const own = body.replace(/<(parent|licenses|organization|developers|dependencies|build|mailingLists|issueManagement|ciManagement|distributionManagement)>[\s\S]*?<\/\1>/g, '');
    const u = tag(own.match(/<scm>([\s\S]*?)<\/scm>/)?.[1], 'url') || tag(own, 'url');
    if (u && !u.includes('$')) url ||= u;
    if ((licence && url) || !parent) break;
    xml = await readPom(tag(parent, 'groupId'), tag(parent, 'artifactId'), tag(parent, 'version'));
  }
  rows.push({ id: `${g}:${a}`, v, licence, url });
}
rows.sort((x, y) => x.id.localeCompare(y.id));
writeFileSync('build/licenses.json', JSON.stringify(rows, null, 1));
const by = {}; for (const r of rows) (by[r.licence || 'NONE'] ||= []).push(r);
for (const [k, l] of Object.entries(by).sort((a, b) => b[1].length - a[1].length)) console.log(l.length, k, k === 'NONE' || l.length < 4 ? l.map(r => `${r.id}:${r.v}`).join(', ') : '');
