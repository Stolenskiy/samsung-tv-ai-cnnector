#!/usr/bin/env bash
# Claude Code Stop hook (Git Bash on Windows, sh/bash elsewhere).
# Runs verify only when inputs of the build changed since the last green run, so a turn that
# only asked the user a question costs nothing. Inputs: everything tracked or untracked (not
# ignored) except Markdown outside docs/specs, docs/ outside docs/specs, and .claude/.
# Red verify: block the stop once (exit 2, reason on stderr). Still red on the next stop
# (stop_hook_active=true): let the turn end with a visible warning so the agent can ask the user.
# Implements: FND-BUILD-R5, FND-BUILD-R6, FND-BUILD-R7, FND-BUILD-R8
set -u
cd "${CLAUDE_PROJECT_DIR:-$(dirname "$0")/..}" || exit 0
input="$(cat 2>/dev/null || true)"

marker="$(git rev-parse --git-path tv-agent-last-green 2>/dev/null)" || exit 0
tmp_index="$(mktemp)" || exit 0
trap 'rm -f "$tmp_index"' EXIT
rm -f "$tmp_index"
export GIT_INDEX_FILE="$tmp_index"
git add -A -- . ':(exclude)docs' ':(exclude)*.md' ':(exclude).claude' >/dev/null 2>&1 || exit 0
git add -A -- docs/specs >/dev/null 2>&1 || true
state="$(git write-tree 2>/dev/null)" || exit 0
unset GIT_INDEX_FILE

if [ -f "$marker" ] && [ "$(cat "$marker")" = "$state" ]; then
  exit 0
fi

log="$(mktemp)"
if ./scripts/verify.sh >"$log" 2>&1; then
  printf '%s\n' "$state" >"$marker"
  rm -f "$log"
  exit 0
fi

summary="$(grep -E 'FAILED|error:|What went wrong|> Task .*FAILED|Tests? .* failed' "$log" | head -20)"
tail_lines="$(tail -25 "$log")"
rm -f "$log"
if printf '%s' "$input" | grep -Eq '"stop_hook_active"[[:space:]]*:[[:space:]]*true'; then
  msg="verify is still red; the turn ends so the user can help. Run ./scripts/verify.sh to see the failure."
  printf '{"systemMessage": "%s"}\n' "$msg"
  exit 0
fi
{
  echo "scripts/verify.sh is red. Fix the build before ending the turn (or explain to the user why you cannot)."
  echo "$summary"
  echo "--- last lines ---"
  echo "$tail_lines"
} >&2
exit 2
