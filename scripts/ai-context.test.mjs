import { readFileSync } from 'node:fs';
import test from 'node:test';
import assert from 'node:assert/strict';
import { createHash } from 'node:crypto';
import { credentials, execute } from './ai-context.mjs';

const revision = 'a'.repeat(40);
const body = Buffer.from('# Example');
const blob = createHash('sha1').update('blob ' + body.length + '\0').update(body).digest('hex');
const auth = () => ({ source: 'git', token: 'fixture' });
const file = { type: 'file', sha: blob, encoding: 'base64', content: body.toString('base64') };

test('invalid arguments fail before credentials are requested', async () => {
  for (const args of [['read'], ['read', '../x'], ['read', 'x/y'], ['list', 'x'],
    ['read', 'x', '--ref', 'main'], ['read', 'https://example.org'], ['read', 'x;echo']]) {
    await assert.rejects(execute(args, () => assert.fail()), /INVALID_/);
  }
});

test('gh is preferred, missing gh falls back to Git HTTPS with CRLF or LF', () => {
  assert.equal(credentials(() => ({ status: 0, stdout: 'fixture\n' })).source, 'gh');
  for (const sep of ['\n', '\r\n']) {
    const result = credentials((command, args, opts) => {
      if (command === 'gh') return { status: 1 };
      assert.deepEqual(args, ['credential', 'fill']);
      assert.match(opts.input, /host=github\.com\npath=aepisode\/aepisode-workspace\.git/);
      return { status: 0, stdout: 'username=test' + sep + 'password=fixture' + sep };
    });
    assert.deepEqual(result, auth());
  }
  assert.throws(() => credentials(() => ({ status: 1 })), /AUTH_REQUIRED/);
});

test('read pins main, checks blobs and fetches only requested IDs once', async () => {
  for (const pinned of [false, true]) {
    const paths = [];
    const result = await execute(['read', 'one', 'two', 'one', ...(pinned ? ['--ref', revision] : [])],
      auth, async (url, opts) => {
        assert.equal(opts.method, 'GET');
        assert.equal(opts.redirect, 'error');
        assert.equal(new URL(url).origin, 'https://api.github.com');
        paths.push(url);
        if (url.endsWith('/git/ref/heads/main')) return Response.json({ object: { sha: revision } });
        assert.equal(new URL(url).search, '?ref=' + revision);
        if (new URL(url).pathname.endsWith('/specs')) {
          return Response.json(['one', 'two', 'unused'].map(id => ({ ...file, name: id + '.md' })));
        }
        return Response.json(file);
      });
    assert.equal(paths.length, pinned ? 3 : 4);
    assert.equal(result.match(/# Example/g).length, 2);
    assert.doesNotMatch(result, /fixture|unused/);
  }
});

test('HTTP errors never echo response or credential details', async () => {
  for (const [status, code] of [[401, 'AUTH_REQUIRED'], [403, 'ACCESS_DENIED'],
    [404, 'REPO_OR_REF_NOT_FOUND'], [429, 'RATE_LIMITED'], [500, 'HTTP_ERROR']]) {
    await assert.rejects(execute(['check'], auth, async () => new Response('fixture', { status })),
      e => e.message.startsWith(code) && !e.message.includes('fixture'));
  }
  await assert.rejects(execute(['list'], auth, () => { throw Error('fixture'); }), /NETWORK_ERROR/);
});

test('reject mismatched content and unknown IDs', async () => {
  const request = async url => Response.json(url.includes('.md?')
    ? { ...file, content: 'eA==' } : [{ ...file, name: 'one.md' }]);
  await assert.rejects(execute(['read', 'one', '--ref', revision], auth, request), /CONTENT_MISMATCH/);
  await assert.rejects(execute(['read', 'missing', '--ref', revision], auth, request), /SPEC_NOT_FOUND/);
});


test('a plan keeps the check revision for primary and related specs after main moves', async () => {
  let main = revision;
  const request = async url => {
    const { pathname, searchParams } = new URL(url);
    if (pathname.endsWith('/git/ref/heads/main')) return Response.json({ object: { sha: main } });
    assert.equal(searchParams.get('ref'), revision);
    if (pathname.endsWith('/specs')) {
      return Response.json(['primary', 'related'].map(id => ({ type: 'file', name: id + '.md', sha: blob })));
    }
    return Response.json(file);
  };

  const check = await execute(['check'], auth, request);
  const pinned = check.match(/^Revision: ([a-f0-9]{40})$/m)?.[1];
  assert.equal(pinned, revision);
  for (const id of ['primary', 'related']) {
    const result = await execute(['read', id, '--ref', pinned], auth, request);
    assert.ok(result.includes('Revision: ' + revision));
    assert.ok(result.includes('<!-- Spec: ' + id + ' -->'));
    main = 'b'.repeat(40);
  }
});

test('list and first read stay on the assigned revision without resolving main', async () => {
  const request = async url => {
    assert.equal(new URL(url).search, '?ref=' + revision);
    return Response.json(url.includes('.md?') ? file : [{ ...file, name: 'old.md' }]);
  };
  const list = await execute(['list', '--ref', revision], auth, request);
  assert.ok(list.endsWith('Revision: ' + revision + '\nold'));
  assert.match(await execute(['read', 'old', '--ref', revision], auth, request), /# Example/);
  for (const args of [['--ref'], ['--ref', 'main'], ['old', '--ref', revision], ['--ref', revision, 'x']]) {
    await assert.rejects(execute(['list', ...args], () => assert.fail()), /INVALID_/);
  }
});

test('list and read enforce the same 120-character ID limit', async () => {
  const id = 'a'.repeat(120);
  const request = async url => {
    if (url.endsWith('/heads/main')) return Response.json({ object: { sha: revision } });
    if (url.includes('.md?')) return Response.json(file);
    return Response.json([id, id + 'b'].map(name => ({ ...file, name: name + '.md' })));
  };
  const list = await execute(['list'], auth, request);
  assert.deepEqual(list.split('\n').slice(2), [id]);
  assert.match(await execute(['read', id], auth, request), /# Example/);
  await assert.rejects(execute(['read', id + 'b'], () => assert.fail()), /INVALID_SPEC_ID/);
});

test('Git fallback suppresses askpass and terminal prompts', () => {
  let checked = false;
  assert.throws(() => credentials((cmd, args, { env }) => {
    if (cmd === 'git') {
      assert.equal(env.GIT_ASKPASS, '');
      assert.equal(env.SSH_ASKPASS, '');
      assert.equal(env.GIT_TERMINAL_PROMPT, '0');
      assert.equal(env.GCM_INTERACTIVE, 'Never');
      checked = true;
    }
    return { status: 1 };
  }), /AUTH_REQUIRED/);
  assert.ok(checked);
});

test('distinguish unavailable inline content from malformed files', async () => {
  for (const [encoding, error] of [['none', /CONTENT_NOT_INLINE.*1 MB/], ['unknown', /INVALID_RESPONSE/]]) {
    const request = async url => Response.json(url.includes('.md?')
      ? { ...file, encoding, content: '', size: 1048577 } : [{ ...file, name: 'one.md' }]);
    await assert.rejects(execute(['read', 'one', '--ref', revision], auth, request), error);
  }
});

test('both Skills pin discovery and the first read example', () => {
  const skill = dir => readFileSync(new URL('../' + dir + '/skills/aepisode-context/SKILL.md', import.meta.url), 'utf8');
  const text = skill('.agents');
  assert.equal(text, skill('.claude'));
  assert.ok(text.includes('list --ref <40자리-SHA>'));
  assert.ok(text.includes('read story-generation --ref <40자리-SHA>'));
});
