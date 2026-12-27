// PreToolUse guardrail for common mistakes, not a shell parser or sandbox.
// Never execute, persist or echo tool input. Silence preserves the agent's permissions.
import { readFileSync } from 'node:fs';

const invalid = 'Hook 입력을 확인할 수 없습니다. 도구 설정을 확인하세요.';
const sensitive = '민감정보 파일 접근을 중단했습니다. 값이 없는 예시 파일을 사용하세요.';
const dangerous = '데이터 손실 위험이 있는 명령입니다. 범위를 확인하고 개발자가 직접 수행하세요.';

function protectedPath(path) {
  const name = path.split(/[\\/]/).pop().toLowerCase()
    .replace(/(?:\.(?:bak|backup|old)|~)+$/, '');
  if (/\.tfstate(?:\.|$)/.test(name)) return true;
  if (/^\.env(?:\.[\w.-]+)?\.(example|sample|template)$/.test(name)) return false;
  return /^\.env(?:\.|$)/.test(name)
    || /\.(env|tfvars(?:\.json)?)$/.test(name)
    || /\.(pem|p12|pfx|jks|key)$/.test(name)
    || /^application-(prod|production)\.(ya?ml|properties)$/.test(name)
    || /^(id_rsa|id_ed25519|\.git-credentials|\.netrc)$/.test(name);
}

// Only exempt standalone literal output. Inspect the original text before
// splitting so a pipe, redirect or nested expression cannot inherit the exemption.
function literalOutput(command) {
  return /^(?:echo|Write-Output|Write-Host)[ \t]+(?:'[^'\r\n]*'|"[^"\r\n]*"|[\w.:/\\-]+)$/i.test(command.trim())
    && !/[$`<>|;&()]/.test(command);
}

// Ignore only a literal first pattern, never a path or a redirection target.
// Unknown flags can consume an argument or change the meaning of the first path.
function maskSearchPattern(part) {
  const prefix = part.match(/^\s*(?:(?:git\s+)?grep(?:\s+-[rRnFiw]+)*|rg(?:\s+-[nFiw]+)*)(?:\s+(?:-e|--regexp|--))?\s+/);
  if (!prefix) return part;
  return part.slice(prefix[0].length).replace(
    /^(?:process\.env|'process\.env'|"process\.env")(?=\s|[<>]|$)/, '',
  );
}

function unsafeCommand(command) {
  const printing = literalOutput(command);
  // Reject obvious destructive operations even in chained commands and wrappers.
  for (const part of command.split(/[\r\n;&|]+/)) {
    const line = part.replace(/["']/g, '');
    const args = line.trim().split(/\s+/);
    const paths = maskSearchPattern(part).replace(/["']/g, '').split(/[\s<>]+/);
    if (!printing && paths.some(arg => protectedPath(arg.replace(/[),]+$/, '')))) return sensitive;
    const git = line.match(/\bgit(?:\.exe)?\s+(?:(?:-C|-c|--git-dir|--work-tree)\s+\S+\s+|--\S+\s+)*(reset|push|clean)\b(.*)/i);
    if (git) {
      const [, action, tail] = git;
      const flags = tail.trim().split(/\s+/);
      switch (action.toLowerCase()) {
        case 'reset':
          if (flags.includes('--hard')) return dangerous;
          break;
        case 'clean':
          if (flags.some(f => f === '--force' || /^-[a-zA-Z]*f/.test(f))
              && !flags.some(f => f === '--dry-run' || /^-[a-zA-Z]*n/.test(f))) return dangerous;
          break;
        case 'push':
          if (flags.some(f => /^--force(?:-|=|$)|^-[a-zA-Z]*f|^\+|^--mirror$/.test(f))) return dangerous;
      }
    }
    if (/\bdocker(?:\.exe)?(?:\s+|-)compose\b.*\sdown\b/i.test(line)
        && args.some(f => f === '--volumes' || /^-[a-zA-Z]*v/.test(f))) return dangerous;
    if (/\bterraform(?:\.exe)?\s+(?:-chdir=\S+\s+)?(?:destroy\b|apply\b.*\s-destroy\b)/i.test(line)) return dangerous;
  }
}

function inspect({ tool_name: tool, tool_input: input }) {
  if (!input || typeof input !== 'object') return invalid;
  if (tool === 'Bash' || tool === 'PowerShell') {
    return typeof input.command === 'string' ? unsafeCommand(input.command) : invalid;
  }
  if (tool === 'apply_patch') {
    if (typeof input.command !== 'string') return invalid;
    const paths = [...input.command.matchAll(/^\*\*\* (?:Add File|Update File|Delete File|Move to): (.+)$/gm)];
    if (!paths.length) return invalid;
    return paths.some(([, path]) => protectedPath(path.trim())) ? sensitive : undefined;
  }
  const path = tool === 'NotebookEdit' ? input.notebook_path : input.file_path;
  if (typeof path !== 'string' || !path) return invalid;
  return protectedPath(path) ? sensitive : undefined;
}

let reason;
try {
  reason = inspect(JSON.parse(readFileSync(0, 'utf8').replace(/^\uFEFF/, '')));
} catch {
  reason = invalid;
}
if (reason) {
  console.log(JSON.stringify({
    hookSpecificOutput: {
      hookEventName: 'PreToolUse',
      permissionDecision: 'deny',
      permissionDecisionReason: reason,
    },
  }));
}
