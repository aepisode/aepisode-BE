#!/usr/bin/env node
// Run in a trusted checkout. Only .agents/skills/aepisode-* is authoritative.
import { lstatSync, mkdirSync, readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import { fileURLToPath } from 'node:url';

const root = fileURLToPath(new URL('../', import.meta.url));
const destination = join(root, '.claude', 'skills');

function inspect(path) {
  const stat = lstatSync(path, { throwIfNoEntry: false });
  if (stat?.isSymbolicLink()) throw new Error('Refusing link: ' + path);
  return stat;
}

// Index directories too, so type conflicts are detected before the first write.
function scan(tool) {
  const entries = new Map();
  let base = root;
  for (const part of [tool, 'skills']) {
    base = join(base, part);
    const stat = inspect(base);
    if (!stat) return entries;
    if (!stat.isDirectory()) throw new Error('Expected directory: ' + base);
  }

  function visit(key) {
    const path = join(base, key);
    const stat = inspect(path);
    if (stat.isDirectory()) {
      entries.set(key, null);
      for (const name of readdirSync(path).sort()) visit(key + '/' + name);
    } else if (stat.isFile() && stat.nlink === 1) {
      entries.set(key, readFileSync(path));
    } else {
      throw new Error('Unsupported file or hard link: ' + path);
    }
  }

  for (const name of readdirSync(base).sort()) {
    if (!name.startsWith('aepisode-')) continue;
    if (!/^aepisode-[a-z0-9]+(?:-[a-z0-9]+)*$/.test(name)) {
      throw new Error('Invalid skill name: ' + name);
    }
    visit(name);
    if (tool === '.agents' && !entries.get(name + '/SKILL.md')) {
      throw new Error('Missing SKILL.md: ' + name);
    }
  }
  return entries;
}

function main(args) {
  const [mode] = args;
  if (args.length > 1 || (args.length && !['--check', '--dry-run'].includes(mode))) {
    throw new Error('Usage: node scripts/sync-skills.mjs [--check | --dry-run]');
  }
  const source = scan('.agents');
  if (!source.size) throw new Error('No aepisode-* skills in .agents/skills');
  const target = scan('.claude');
  const changes = [];
  for (const [key, data] of source) {
    const old = target.get(key);
    if (old !== undefined && (data === null) !== (old === null)) {
      throw new Error('File/directory conflict: ' + key);
    }
    if (data !== null && (old === undefined || !data.equals(old))) changes.push(key);
  }
  const extras = [...target].filter(([key, data]) => data !== null && !source.has(key));
  for (const key of changes) {
    const exists = target.has(key);
    console.log(exists ? 'UPDATE' : 'CREATE', key);
    if (mode) continue;
    const path = join(destination, key);
    mkdirSync(dirname(path), { recursive: true });
    writeFileSync(path, source.get(key), { flag: exists ? 'w' : 'wx' });
  }
  for (const [key] of extras) console.warn('EXTRA (kept)', key);
  console.log(mode ?? 'sync', changes.length, 'changes,', extras.length, 'extra files');
  if (mode === '--check' && (changes.length || extras.length)) process.exitCode = 1;
}

try {
  main(process.argv.slice(2));
} catch (error) {
  console.error(error.message);
  process.exitCode = 2;
}
