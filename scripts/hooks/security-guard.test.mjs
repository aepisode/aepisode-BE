import assert from 'node:assert/strict';
import { spawnSync } from 'node:child_process';
import { readFileSync } from 'node:fs';
import { dirname, join } from 'node:path';
import test from 'node:test';
import { fileURLToPath } from 'node:url';

const dir = dirname(fileURLToPath(import.meta.url));
const root = join(dir, '../..');
const guard = join(dir, 'security-guard.mjs');
const event = (tool_name, tool_input) => JSON.stringify({ hook_event_name: 'PreToolUse', tool_name, tool_input });

function run(input, deny, command = process.execPath, args = [guard]) {
  const result = spawnSync(command, args, {
    input, encoding: 'utf8', cwd: dir, timeout: 5000,
    env: { ...process.env, CLAUDE_PROJECT_DIR: root },
  });
  assert.equal(result.status, 0, result.stderr);
  assert.equal(result.stderr, '');
  assert.ok(!result.stdout.includes('PRIVATE_MARKER'));
  if (!deny) return assert.equal(result.stdout, '');
  assert.ok(result.stdout.trim(), 'Expected a deny response from the hook');
  const output = JSON.parse(result.stdout).hookSpecificOutput;
  assert.equal(output.hookEventName, 'PreToolUse');
  assert.equal(output.permissionDecision, 'deny');
  assert.ok(output.permissionDecisionReason);
}

test('destructive commands are data only', () => {
  for (const command of [
    'git reset --hard HEAD', 'git -C repo push origin +main', 'git push --force-with-lease',
    'git push -f', 'git clean -fdx', 'git status && git clean -df',
    'docker compose down -v', 'docker-compose -f compose.yaml down --volumes',
    'terraform destroy', 'terraform -chdir=infra apply -destroy',
  ]) run(event('Bash', { command }), true);
});

test('safe commands retain default permission checks', () => {
  for (const command of [
    'git status', 'git diff', 'git clean -nfd', 'git push origin feature',
    'docker compose down', 'node scripts/ai-context.mjs check', 'node scripts/sync-skills.mjs --check',
    '.\\gradlew.bat test', './gradlew check', 'cat .env.example',
  ]) run(event('Bash', { command }), false);
});

test('literal filenames in standalone output do not imply file access', () => {
  for (const command of [
    "Write-Output 'probe-only.pem'", 'echo .env', 'Write-Host "C:\\a b\\server.pem"',
    'echo "example: .env"', 'write-output .env.local',
  ]) run(event('Bash', { command }), false);
  run(event('PowerShell', { command: "Write-Output 'server.pem'" }), false);
});

test('output does not exempt reads, redirects, pipelines or chained commands', () => {
  for (const command of [
    'cat server.pem', 'Get-Content .env', 'echo safe >.env', 'echo safe>.env',
    'echo $(cat .env)', 'Write-Output (Get-Content server.pem)',
    'echo ok | cat .env', 'echo ok && git reset --hard', 'Write-Output ok; Get-Content .env',
  ]) run(event('Bash', { command }), true);
});

test('only the process.env search pattern is exempt', () => {
  for (const command of [
    'grep -rn process.env scripts', 'rg process.env', "rg -n 'process.env' scripts",
    'git grep -F "process.env"', 'grep -e process.env scripts', 'rg -- process.env',
  ]) run(event('Bash', { command }), false);
  for (const command of [
    'cat process.env', 'grep token process.env', 'rg process.env process.env',
    'grep -rn process.env scripts >prod.env', 'rg process.env | cat process.env',
    'rg --files process.env', 'grep -f process.env scripts', 'grep -n ./process.env',
    'rg process.env <process.env', 'rg "other process.env" scripts',
  ]) run(event('Bash', { command }), true);
  run(event('Read', { file_path: 'process.env' }), true);
});

test('backup suffixes retain original file protection across tools', () => {
  for (const file_path of [
    'prod.env.bak', 'infra/terraform.tfvars.bak', 'terraform.tfvars.json.backup',
    'C:\\keys\\DEV.ENV.OLD', 'prod.env~', 'server.pem.bak.old~', 'terraform.tfstate~',
  ]) run(event('Read', { file_path }), true);
  run(event('PowerShell', { command: 'Get-Content prod.env.bak' }), true);
  run(event('Bash', { command: 'cat terraform.tfvars.json.bak' }), true);
  run(event('Edit', { file_path: 'prod.env.backup' }), true);
  run(event('apply_patch', { command: '*** Update File: prod.env.old\n' }), true);
  for (const file_path of ['notes.bak', 'prod.env.example', 'terraform.tfvars.example', '.env.sample']) {
    run(event('Read', { file_path }), false);
  }
});

test('environment and Terraform files are protected across tool inputs', () => {
  for (const file_path of [
    'deploy/env/prod.env', 'deploy/env/dev.env', 'infra/terraform/terraform.tfvars',
    'app.auto.tfvars.json', 'terraform.tfstate', 'terraform.tfstate.backup',
    'terraform.tfstate.1234567890.backup', 'C:\\infra\\DEPLOY.ENV',
  ]) {
    run(event('Read', { file_path }), true);
    run(event('Bash', { command: 'cat "' + file_path + '"' }), true);
  }
  run(event('PowerShell', { command: 'Get-Content "C:\\my infra\\prod.tfvars"' }), true);
  run(event('Bash', { command: 'echo value >deploy/env/dev.env' }), true);
  run(event('Edit', { file_path: 'prod.tfvars.json' }), true);
  run(event('apply_patch', { command: '*** Begin Patch\n*** Update File: terraform.tfstate\n*** End Patch' }), true);
});

test('examples, unrelated extensions and standalone filename output stay allowed', () => {
  for (const file_path of [
    'deploy/env/prod.env.example', 'deploy/env/dev.env.example',
    'infra/terraform/terraform.tfvars.example', 'main.tf', 'terraform.tfstateful',
  ]) {
    run(event('Read', { file_path }), false);
    run(event('Bash', { command: 'cat ' + file_path }), false);
  }
  run(event('Bash', { command: 'echo deploy/env/prod.env' }), false);
  run(event('PowerShell', { command: "Write-Output 'terraform.tfstate.backup'" }), false);
});

test('sensitive files, malformed input and confidentiality', () => {
  run(event('PowerShell', { command: 'Get-Content "C:\\a b\\.env.local"' }), true);
  run(event('Bash', { command: 'cat .env # PRIVATE_MARKER' }), true);
  for (const file_path of ['.env', 'keys/server.pem', 'test.P12', 'config/application-prod.yml']) {
    run(event('Read', { file_path }), true);
  }
  run(event('Write', { file_path: '.env', content: 'PRIVATE_MARKER' }), true);
  run(event('Edit', { file_path: 'src/Example.java' }), false);
  run(event('Bash', {}), true);
  run('{PRIVATE_MARKER', true);
});

test('patch checks every path including moves, not patch content', () => {
  const command = '*** Begin Patch\n*** Update File: README.md\n+cat .env\n';
  run(event('apply_patch', { command: command + '*** End Patch' }), false);
  run(event('apply_patch', { command: command + '*** Delete File: .env\n*** End Patch' }), true);
  run(event('apply_patch', { command: command + '*** Move to: cert.pem\n*** End Patch' }), true);
});

for (const [config, tool] of [['.codex/hooks.json', 'apply_patch'], ['.claude/settings.json', 'Read']]) {
  test(config + ' invokes the guard from a subdirectory', () => {
    const [rule] = JSON.parse(readFileSync(join(root, config), 'utf8')).hooks.PreToolUse;
    for (const name of ['Bash', tool]) assert.match(name, new RegExp(rule.matcher));
    const [hook] = rule.hooks;
    assert.equal(hook.type, 'command');
    // Exercise only the trusted hook launcher. Never pass the sample command to a shell.
    const shell = process.platform === 'win32'
      ? join(process.env.ProgramFiles, 'Git', 'bin', 'bash.exe') : '/bin/bash';
    run(event('Bash', { command: 'git reset --hard' }), true, shell, ['-c', hook.command]);
    run(event('Bash', { command: 'cat deploy/env/prod.env' }), true, shell, ['-c', hook.command]);
    run(event('Bash', { command: 'cat terraform.tfvars.example' }), false, shell, ['-c', hook.command]);
    run(event('Bash', { command: 'git status' }), false, shell, ['-c', hook.command]);
  });
}
