---
name: build-review-loop
description: >-
  Coordinates an iterative pre-commit loop where Claude Code builds or fixes code,
  Gradle tests run, and Codex CLI reviews the uncommitted diff in read-only mode
  and returns structured findings to feed back to Claude. Use when the user asks
  to run the Claude/Codex build-review loop, have Codex review Claude's changes
  before committing, or fix pre-commit findings iteratively in PumaTrader.
---

# Build → Test → Review Loop (Antigravity Coordinator)

Antigravity coordinates three components without committing until the user approves:

1. **Claude Code** (`claude -p --output-format json`) builds the task and fixes findings by resuming its session (`--resume <session-id>`).
2. **Verification** runs the test command (default: `./gradlew build`, or a targeted module task such as `./gradlew :puma-model:test` while iterating, then `./gradlew build` before final sign-off).
3. **Codex CLI** (`codex exec -s read-only --output-schema ...`) inspects the uncommitted diff against `HEAD` (or `--base`) and [CLAUDE.md](../../../CLAUDE.md), returning structured JSON findings.

Helper script: [scripts/run_loop.py](./scripts/run_loop.py)
Review schema: [schemas/codex-review.schema.json](./schemas/codex-review.schema.json)

## Prerequisites

Verify tool discovery first:

```bash
python3 .agents/skills/build-review-loop/scripts/run_loop.py check
```

Notes:
- `run_loop.py` finds `claude` on `PATH` (or `/opt/homebrew/bin/claude` / `CLAUDE_BIN`).
- `run_loop.py` finds `codex` on `PATH`, or falls back to the ChatGPT-bundled CLI at `/Applications/ChatGPT.app/Contents/Resources/codex-cli/bin/codex` (or `CODEX_BIN`).
- Both CLIs call external APIs and read user auth state outside the repo, so running them via `run_command` may require running outside the sandbox with user approval.

## Modes

### 1. Full Automated Loop (New Task)

```bash
python3 .agents/skills/build-review-loop/scripts/run_loop.py run \
  --task "Implement <task> according to docs/specs/<area>.md" \
  --test-cmd "./gradlew build" \
  --max-rounds 3
```

For large tasks, put the prompt in a temp file and pass `--task-file /tmp/task.md`.

### 2. Review + Fix Existing Uncommitted Changes

When changes are already in the working tree:

```bash
python3 .agents/skills/build-review-loop/scripts/run_loop.py run \
  --skip-initial-build \
  --test-cmd "./gradlew :puma-model:test" \
  --max-rounds 3
```

### 3. Step-by-Step Coordination

Use individual subcommands when Antigravity should inspect and steer each round:

```bash
python3 .agents/skills/build-review-loop/scripts/run_loop.py claude-build --task "..."
python3 .agents/skills/build-review-loop/scripts/run_loop.py test --state-dir <run_dir> --test-cmd "./gradlew :puma-model:test"
python3 .agents/skills/build-review-loop/scripts/run_loop.py codex-review --state-dir <run_dir> --round 1 --test-status passed
python3 .agents/skills/build-review-loop/scripts/run_loop.py claude-fix --state-dir <run_dir> --round 1
```

## Defaults and Policy

- **Max rounds:** `3` (override with `--max-rounds`).
- **Blocking findings:** real bugs, determinism/architecture/value-type/parity/security/license-header issues, spec drift, and missing/weakened tests (`critical`, `high`, `medium`, or `blocking: true`; pure `style` nits do not block unless `--block-all` is set).
- **Test-failure shortcut:** if tests fail, the loop skips Codex review for that round and sends the failure tail straight back to Claude.
- **No auto-commit:** Claude is restricted from committing or pushing (`--allowedTools` excludes commit/push), and the loop stops before `git commit` when Codex approves or max rounds are hit.
- **Clean repo:** all prompts, diffs, logs, session IDs, and review JSON files are stored under `/tmp/puma-review-loop/<timestamp>/` (override with `--state-dir`).

## Coordinator Checklist After Running

1. Check exit code:
   - `0`: Codex approved with zero blocking issues (ready for user commit approval).
   - `2`: Max rounds reached with remaining blocking findings or test failures — summarize them and ask the user how to proceed.
   - Other non-zero: CLI/auth/execution error — inspect `<run_dir>/*.stderr.log`.
2. Show the user `git status --short`, a summary of the changes, the test result, any non-blocking notes or residual risks from Codex, and the `<run_dir>` path.
3. Ask for explicit approval before running `git commit` or pushing a branch.
