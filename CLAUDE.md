@AGENTS.md

## Claude Code specifics

- Subagent `spec-reviewer` (`.claude/agents/spec-reviewer.md`, read-only): run it at session end.
  It cannot run git, so first write the diff to a file, e.g.
  `git diff <base-commit> > build/spec-review.diff`, and pass that path plus the spec path.
  `git diff` leaves out untracked files: commit new files first, or `git add -N` them.
- Skills: `write-spec` (write and approve a spec), `on-device-check` (prepare, run and record a
  hardware check with the user).
- `.claude/settings.json` denies reading `~/.tv-agent/secrets/**` and token or `.env` files.
- The Stop hook runs `scripts/stop-hook.sh` after every turn: it runs verify only when source,
  build files, `features.json` or specs changed since the last green run. When verify is red it
  blocks the stop once with the failure; if it is still red on the next stop, the turn ends with
  a visible warning so you can ask the user for help. Tell the user verify is red in that case.
- Register the server for Claude Code debugging with
  `claude mcp add tv-agent -- java -jar <absolute path>/mcp-server/build/libs/tv-agent.jar`.
