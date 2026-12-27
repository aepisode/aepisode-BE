#!/usr/bin/env node
// Run only from a trusted checkout. No cache, shell interpolation or credential logging.
import { spawnSync } from 'node:child_process';
import { createHash } from 'node:crypto';
import { resolve } from 'node:path';
import { fileURLToPath } from 'node:url';

const repo = 'aepisode/aepisode-workspace';
const api = 'https://api.github.com/repos/' + repo;
const directory = '/contents/ai-context/specs';
const idPattern = /^[a-z0-9]+(?:-[a-z0-9]+)*$/;
const validId = id => id.length <= 120 && idPattern.test(id);
const shaPattern = /^[a-f0-9]{40}$/;
const usage = 'Usage: node scripts/ai-context.mjs check | list [--ref <40-char SHA>] | read <id> [id ...] [--ref <40-char SHA>]';

class ContextError extends Error {}

function fail(code, hint) {
  throw new ContextError(code + ': ' + hint);
}

export function parse(args) {
  const [command, ...ids] = args;
  if (['check', 'list'].includes(command) && !ids.length) return { command };
  if (command !== 'read' && command !== 'list') fail('INVALID_ARGUMENT', usage);
  let ref;
  const i = ids.indexOf('--ref');
  if (i >= 0) {
    if (i !== ids.length - 2 || !shaPattern.test(ids[i + 1])) fail('INVALID_REF', usage);
    ref = ids.splice(i)[1];
  }
  if (command === 'list') {
    if (ids.length) fail('INVALID_ARGUMENT', usage);
    return { command, ref };
  }
  if (!ids.length) fail('INVALID_ARGUMENT', usage);
  if (ids.some(id => !validId(id))) fail('INVALID_SPEC_ID', usage);
  return { command, ids: [...new Set(ids)], ref };
}

export function credentials(run = spawnSync) {
  const options = {
    encoding: 'utf8', windowsHide: true, timeout: 15000,
    // Empty GIT_ASKPASS overrides core.askPass and SSH_ASKPASS without disabling stored helpers.
    env: {
      ...process.env, GIT_ASKPASS: '', SSH_ASKPASS: '', GIT_TERMINAL_PROMPT: '0',
      GCM_INTERACTIVE: 'Never', GH_PROMPT_DISABLED: '1'
    }
  };
  // A single HTTP client enforces the same host and redirect policy for both helpers.
  const gh = run('gh', ['auth', 'token', '--hostname', 'github.com'], options);
  if (gh.status === 0 && gh.stdout.trim()) return { source: 'gh', token: gh.stdout.trim() };
  const git = run('git', ['credential', 'fill'], {
    ...options, input: 'protocol=https\nhost=github.com\npath=' + repo + '.git\n\n'
  });
  if (git.error?.code === 'ENOENT') fail('GIT_NOT_FOUND', 'Git 또는 인증된 GitHub CLI가 필요합니다.');
  const token = git.stdout?.match(/^password=([^\r\n]+)/m)?.[1];
  if (git.status !== 0 || !token) fail('AUTH_REQUIRED', 'Git HTTPS 인증 또는 gh auth login을 확인하세요.');
  return { source: 'git', token };
}

async function get(path, auth, request, missing) {
  let res;
  try {
    res = await request(api + path, {
      method: 'GET', redirect: 'error', signal: AbortSignal.timeout(15000),
      headers: { Authorization: 'Bearer ' + auth.token, Accept: 'application/vnd.github+json',
        'User-Agent': 'aepisode-context' }
    });
  } catch {
    fail('NETWORK_ERROR', 'GitHub 연결, 시간 초과 또는 리다이렉트 차단을 확인하세요.');
  }
  if (res.status === 429 || (res.status === 403 &&
      (res.headers.get('x-ratelimit-remaining') === '0' || res.headers.has('retry-after')))) {
    fail('RATE_LIMITED', 'GitHub 요청 제한 후 다시 시도하세요.');
  }
  if (res.status === 401) fail('AUTH_REQUIRED', auth.source + ' 인증을 갱신하세요.');
  if (res.status === 403) fail('ACCESS_DENIED', auth.source + ' 계정의 Workspace 읽기 권한을 확인하세요.');
  if (res.status === 404) fail(missing, 'Workspace 접근 권한, 경로 및 버전을 확인하세요.');
  if (res.status === 422) fail('INVALID_REF', '커밋 SHA를 확인하세요.');
  if (!res.ok) fail('HTTP_ERROR', 'GitHub HTTP ' + res.status);
  try { return await res.json(); } catch { fail('INVALID_RESPONSE', 'JSON 응답을 확인하세요.'); }
}

export async function execute(args, authenticate = credentials, request = fetch) {
  const { command, ids, ref } = parse(args);
  const auth = authenticate();
  // Resolve main once without requesting commit messages, patches or unrelated files.
  const sha = ref ?? (await get('/git/ref/heads/main', auth, request, 'REPO_OR_REF_NOT_FOUND'))?.object?.sha;
  if (!shaPattern.test(sha)) fail('INVALID_REF', '커밋을 확인할 수 없습니다.');
  const suffix = '?ref=' + sha;
  const entries = await get(directory + suffix, auth, request, 'SPEC_DIRECTORY_NOT_FOUND');
  if (!Array.isArray(entries)) fail('INVALID_RESPONSE', '목록이 아닙니다.');
  const files = new Map();
  for (const entry of entries) {
    if (entry.type !== 'file' || !entry.name.endsWith('.md')) continue;
    const id = entry.name.slice(0, -3);
    if (validId(id)) files.set(id, entry.sha);
  }
  const header = 'Workspace: ' + repo + '\nRevision: ' + sha;
  if (!files.size) fail('NO_SPECS', '공통 명세가 없습니다.');
  if (command === 'check') return header + '\nAuth: ' + auth.source + '\nSpecs: ' + files.size + '\nREADY';
  if (command === 'list') return [header, ...[...files.keys()].sort()].join('\n');
  for (const id of ids) if (!files.has(id)) fail('SPEC_NOT_FOUND', id + ' (list로 확인하세요.)');
  const output = [header];
  for (const id of ids) {
    const file = await get(directory + '/' + id + '.md' + suffix, auth, request, 'SPEC_NOT_FOUND');
    if (file?.type === 'file' && file.encoding === 'none' && !file.content) {
      fail('CONTENT_NOT_INLINE', 'GitHub가 본문을 제공하지 않았습니다. 명세가 1 MB를 초과하는지 확인하세요.');
    }
    if (file?.type !== 'file' || file.encoding !== 'base64' || typeof file.content !== 'string') {
      fail('INVALID_RESPONSE', '일반 Markdown 파일만 지원합니다.');
    }
    const bytes = Buffer.from(file.content, 'base64');
    const blob = createHash('sha1').update('blob ' + bytes.length + '\0').update(bytes).digest('hex');
    if (blob !== files.get(id) || blob !== file.sha) fail('CONTENT_MISMATCH', '원본과 응답이 다릅니다.');
    output.push('<!-- Spec: ' + id + ' -->\n' + bytes.toString('utf8'));
  }
  return output.join('\n\n');
}

if (process.argv[1] && resolve(process.argv[1]) === fileURLToPath(import.meta.url)) {
  try {
    if (Number(process.versions.node.split('.')[0]) < 22) fail('NODE_VERSION_ERROR', 'Node.js 22 이상이 필요합니다.');
    console.log(await execute(process.argv.slice(2)));
  } catch (error) {
    console.error(error instanceof ContextError ? error.message : 'CONTEXT_ERROR: 명세 조회 실패');
    process.exitCode = 1;
  }
}
