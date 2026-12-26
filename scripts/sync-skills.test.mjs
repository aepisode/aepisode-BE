import test from 'node:test';
import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { copyFileSync, existsSync, mkdirSync, mkdtempSync, readFileSync,
  rmSync, symlinkSync, writeFileSync } from 'node:fs';
import { tmpdir } from 'node:os';
import { join } from 'node:path';

function fixture(t) {
  const dir = mkdtempSync(join(tmpdir(), 'aepisode-sync-'));
  t.after(() => rmSync(dir, { recursive: true, force: true }));
  const script = join(dir, 'scripts', 'sync-skills.mjs');
  mkdirSync(join(dir, 'scripts'));
  copyFileSync(new URL('./sync-skills.mjs', import.meta.url), script);
  const src = join(dir, '.agents', 'skills', 'aepisode-plan');
  const dst = join(dir, '.claude', 'skills', 'aepisode-plan');
  mkdirSync(src, { recursive: true });
  writeFileSync(join(src, 'SKILL.md'), 'plan');
  function run(expected, ...args) {
    const result = spawnSync(process.execPath, [script, ...args], {
      cwd: join(dir, 'scripts'), encoding: 'utf8',
    });
    assert.equal(result.status, expected, result.stderr + result.stdout);
    return result.stdout + result.stderr;
  }
  return { dir, src, dst, run };
}

test('preview and check are read-only, sync copies nested assets and converges', t => {
  const { src, dst, run } = fixture(t);
  mkdirSync(join(src, 'references'));
  const asset = join('references', '한 글.bin');
  const bytes = Buffer.from([0, 255, 10]);
  writeFileSync(join(src, asset), bytes);
  assert.match(run(0, '--dry-run'), /CREATE/);
  run(1, '--check');
  assert.ok(!existsSync(dst));
  run(0);
  assert.deepEqual(readFileSync(join(dst, asset)), bytes);
  writeFileSync(join(dst, 'SKILL.md'), 'old');
  assert.match(run(1, '--check'), /UPDATE/);
  assert.equal(readFileSync(join(dst, 'SKILL.md'), 'utf8'), 'old');
  run(0);
  assert.equal(readFileSync(join(dst, 'SKILL.md'), 'utf8'), 'plan');
  assert.match(run(0), /0 changes/);
  run(0, '--check');
});

test('unrelated skills ignored, destination-only files reported and kept', t => {
  const { src, dst, run } = fixture(t);
  mkdirSync(join(src, '..', 'personal'));
  run(0);
  assert.ok(!existsSync(join(dst, '..', 'personal')));
  writeFileSync(join(dst, '..', 'local.txt'), 'local');
  run(0, '--check');
  writeFileSync(join(dst, 'extra.md'), 'keep');
  assert.match(run(0), /EXTRA/);
  assert.equal(readFileSync(join(dst, 'extra.md'), 'utf8'), 'keep');
  run(1, '--check');
});

test('invalid arguments and incomplete source fail before writes', t => {
  const { src, dst, run } = fixture(t);
  run(2, '--delete');
  run(2, '--check', '--dry-run');
  mkdirSync(join(src, '..', 'aepisode-verify-plan'));
  assert.match(run(2), /Missing SKILL/);
  assert.ok(!existsSync(dst));
});

test('type conflict prevents partial sync', t => {
  const { src, dst, run } = fixture(t);
  mkdirSync(dst, { recursive: true });
  mkdirSync(join(src, 'references'));
  writeFileSync(join(dst, 'references'), 'keep');
  assert.match(run(2), /conflict/);
  assert.ok(!existsSync(join(dst, 'SKILL.md')));
});

for (const side of ['source', 'destination']) {
  test('rejects links on ' + side, t => {
    const { dir, src, run } = fixture(t);
    const other = join(dir, 'other');
    mkdirSync(other);
    symlinkSync(other, side === 'source' ? join(src, 'references') : join(dir, '.claude'),
      process.platform === 'win32' ? 'junction' : 'dir');
    assert.match(run(2), /Refusing link/);
    assert.ok(!existsSync(join(other, 'skills')));
  });
}
