#!/usr/bin/env python3
# -------------------------------------------------------------------------------------------------
#  PumaTrader. Copyright (C) 2026 PumaTrader contributors.
#
#  Licensed under the GNU Lesser General Public License Version 3.0 (the "License");
#  You may not use this file except in compliance with the License.
#  You may obtain a copy of the License at https://www.gnu.org/licenses/lgpl-3.0.en.html
# -------------------------------------------------------------------------------------------------

"""Coordinate a Claude (build/fix) -> Test -> Codex (pre-commit review) loop.

Antigravity invokes this script to run either the full loop (`run`) or
individual steps (`check`, `claude-build`, `test`, `codex-review`, `claude-fix`).
All run artifacts (prompts, logs, diffs, structured review JSON) are written to
a directory outside the repository so `git status` stays clean.
"""

from __future__ import annotations

import argparse
import datetime as dt
import json
import os
import pathlib
import shutil
import subprocess
import sys
import tempfile
from typing import Any


SKILL_DIR = pathlib.Path(__file__).resolve().parent.parent
DEFAULT_SCHEMA = SKILL_DIR / "schemas" / "codex-review.schema.json"
BUNDLED_CODEX_CANDIDATES = (
    "/Applications/ChatGPT.app/Contents/Resources/codex-cli/bin/codex",
    "/opt/homebrew/bin/codex",
    "/usr/local/bin/codex",
)
DEFAULT_ALLOWED_TOOLS = (
    "Read,Edit,Write,Glob,Grep,"
    "Bash(./gradlew *),"
    "Bash(git status*),Bash(git diff*),Bash(git log*)"
)
MAX_INLINE_DIFF_CHARS = 180_000
MAX_TEST_TAIL_CHARS = 24_000
BLOCKING_SEVERITIES = {"critical", "high", "medium"}


def find_repo_root(start: pathlib.Path | None = None) -> pathlib.Path:
    cwd = (start or pathlib.Path.cwd()).resolve()
    result = subprocess.run(
        ["git", "rev-parse", "--show-toplevel"],
        cwd=cwd,
        text=True,
        capture_output=True,
    )
    if result.returncode == 0:
        return pathlib.Path(result.stdout.strip()).resolve()
    return cwd


def resolve_claude_bin() -> str | None:
    env_bin = os.environ.get("CLAUDE_BIN")
    if env_bin:
        return shutil.which(env_bin) or (env_bin if os.access(env_bin, os.X_OK) else None)
    found = shutil.which("claude")
    if found:
        return found
    for candidate in ("/opt/homebrew/bin/claude", "/usr/local/bin/claude"):
        if os.access(candidate, os.X_OK):
            return candidate
    return None


def resolve_codex_bin() -> str | None:
    env_bin = os.environ.get("CODEX_BIN")
    if env_bin:
        return shutil.which(env_bin) or (env_bin if os.access(env_bin, os.X_OK) else None)
    found = shutil.which("codex")
    if found:
        return found
    for candidate in BUNDLED_CODEX_CANDIDATES:
        if os.access(candidate, os.X_OK):
            return candidate
    return None


def make_run_dir(explicit: str | None) -> pathlib.Path:
    if explicit:
        path = pathlib.Path(explicit).expanduser().resolve()
        path.mkdir(parents=True, exist_ok=True)
        return path
    stamp = dt.datetime.now().strftime("%Y%m%d-%H%M%S")
    base = pathlib.Path(tempfile.gettempdir()) / "puma-review-loop"
    base.mkdir(parents=True, exist_ok=True)
    path = base / stamp
    suffix = 1
    while path.exists():
        suffix += 1
        path = base / f"{stamp}-{suffix}"
    path.mkdir(parents=True, exist_ok=True)
    return path


def load_state(run_dir: pathlib.Path) -> dict[str, Any]:
    state_file = run_dir / "state.json"
    if state_file.exists():
        return json.loads(state_file.read_text(encoding="utf-8"))
    return {}


def save_state(run_dir: pathlib.Path, state: dict[str, Any]) -> None:
    (run_dir / "state.json").write_text(
        json.dumps(state, indent=2, sort_keys=True) + "\n",
        encoding="utf-8",
    )


def load_task(args: argparse.Namespace) -> str:
    if getattr(args, "task_file", None):
        return pathlib.Path(args.task_file).read_text(encoding="utf-8").strip()
    if getattr(args, "task", None):
        return args.task.strip()
    raise SystemExit("Provide --task or --task-file.")


def git_capture(repo_root: pathlib.Path, git_args: list[str]) -> str:
    result = subprocess.run(
        ["git", *git_args],
        cwd=repo_root,
        text=True,
        capture_output=True,
    )
    if result.returncode != 0:
        return f"[git {' '.join(git_args)} exited {result.returncode}]\n{result.stderr.strip()}"
    return result.stdout


def collect_diff_context(repo_root: pathlib.Path, base_ref: str) -> tuple[str, str, list[str]]:
    status = git_capture(repo_root, ["status", "--short"]).strip()
    diff = git_capture(repo_root, ["diff", base_ref])
    untracked_raw = git_capture(repo_root, ["ls-files", "--others", "--exclude-standard"])
    untracked = [line.strip() for line in untracked_raw.splitlines() if line.strip()]
    return status, diff, untracked


def build_claude_prompt(task: str) -> str:
    return f"""You are the builder in a coordinated Claude -> Test -> Codex pre-commit loop.

Repository rules:
- Follow `CLAUDE.md` strictly (architecture, single-thread determinism, value types, Decimal, LGPL headers, porting guidelines).
- Read the relevant spec under `docs/specs/` before changing code.
- Add or update tests for every behavior change. Never weaken, skip, or delete tests to pass.
- Do NOT run `git commit`, `git push`, `git reset`, or `git checkout --`. Leave changes uncommitted for Codex review and user approval.
- Before finishing, run the affected module tests (or note if the coordinator will run the test command).

Task:
{task}

When finished, briefly summarize:
1. Files changed and why.
2. Tests added/updated and what you ran.
3. Any remaining assumptions or risks.
"""


def build_claude_fix_prompt(
    round_num: int,
    test_failure: str | None,
    review: dict[str, Any] | None,
    blocking_issues: list[dict[str, Any]],
) -> str:
    sections = [
        f"Pre-commit feedback from round {round_num}. Address all items below, keep changes minimal and clean, "
        "follow `CLAUDE.md`, and do NOT run `git commit` or `git push`.",
    ]
    if test_failure:
        sections.append("## Test / Build Failure\n```\n" + test_failure + "\n```")
    if review and blocking_issues:
        sections.append(f"## Codex Review Summary\n{review.get('summary', '')}")
        formatted = json.dumps(blocking_issues, indent=2)
        sections.append(f"## Blocking Codex Findings\n```json\n{formatted}\n```")
        non_blocking = [i for i in review.get("issues", []) if i not in blocking_issues]
        if non_blocking:
            sections.append(
                "## Non-Blocking Notes (optional; do not make risky unrelated edits)\n"
                f"```json\n{json.dumps(non_blocking, indent=2)}\n```"
            )
    sections.append(
        "After fixing, re-check the affected code/tests and summarize what changed for each finding ID."
    )
    return "\n\n".join(sections)


def build_codex_review_prompt(
    repo_root: pathlib.Path,
    task: str | None,
    base_ref: str,
    status: str,
    diff: str,
    untracked: list[str],
    round_num: int,
    test_cmd: str,
    test_passed: bool | None,
    prior_review: dict[str, Any] | None,
) -> str:
    diff_block = diff
    truncated_note = ""
    if len(diff_block) > MAX_INLINE_DIFF_CHARS:
        diff_block = diff_block[:MAX_INLINE_DIFF_CHARS]
        truncated_note = (
            f"\n[Diff truncated at {MAX_INLINE_DIFF_CHARS} chars. "
            f"Run `git diff {base_ref}` in {repo_root} to inspect the rest.]\n"
        )

    untracked_block = "\n".join(f"- {p}" for p in untracked) if untracked else "(none)"
    task_block = task.strip() if task else "(Not specified; review the current uncommitted changes.)"
    if test_passed is True:
        test_status = f"PASSED (`{test_cmd}`)"
    elif test_passed is False:
        test_status = f"FAILED (`{test_cmd}`)"
    else:
        test_status = "NOT RUN"

    prior_block = ""
    if prior_review:
        prior_block = (
            "\n## Prior Round Review\n"
            "Verify whether previously reported blocking issues are resolved, and flag any regressions.\n"
            f"```json\n{json.dumps(prior_review, indent=2)}\n```\n"
        )

    return f"""You are Codex, acting as a strict, read-only pre-commit code reviewer in a Claude -> Test -> Codex loop.

This is review round {round_num}. Do NOT modify files or run mutating git commands.

## Task Context
{task_block}

## Test Status
{test_status}

## Repository Rules to Enforce
Read `CLAUDE.md` (and relevant specs in `docs/specs/` if touched) and check for:
- Correctness bugs, edge cases, race conditions, nullability/Error Prone issues.
- Determinism violations (wall-clock calls, nondeterministic HashMap/HashSet iteration, unseeded randomness, identity hash codes).
- Architecture violations (splitting single-thread core state, Spring on hot path, module dependency direction).
- Value type / numeric violations (`double`/`BigDecimal` in engine arithmetic, unsigned `Quantity`, `Decimal` off hot paths, `UnixNanos`).
- Parity risks against NautilusTrader, missing or weakened tests.
- LGPL-3.0 header compliance and "nautilus" naming trademark rules on new/ported files.
- Spec/doc drift when behavior changes.

## Blocking Policy
- Mark `blocking: true` for real bugs, correctness/determinism/architecture/value_types/parity/security/license_header issues, meaningful spec drift, or missing/weakened tests (typically severity `critical`, `high`, or `medium`).
- Pure style preferences or optional polish should be `severity: "nit"` or `"low"` with `blocking: false`.
- Set `verdict` to `"approve"` ONLY when there are zero blocking issues (`blocking_count: 0`). Otherwise set `verdict` to `"changes_requested"`.
- Return ONLY JSON matching the provided output schema.

## Working Tree Status (`git status --short`)
```
{status or "(clean)"}
```

## Untracked Files (inspect directly if relevant)
{untracked_block}
{prior_block}
## Diff (`git diff {base_ref}`)
```diff
{diff_block}
```
{truncated_note}
"""


def parse_claude_json(stdout: str) -> tuple[str | None, str]:
    text = stdout.strip()
    if not text:
        return None, ""
    try:
        payload = json.loads(text)
    except json.JSONDecodeError:
        return None, text
    if isinstance(payload, dict):
        session_id = payload.get("session_id")
        result = payload.get("result")
        if result is None:
            result = json.dumps(payload, indent=2)
        elif not isinstance(result, str):
            result = json.dumps(result, indent=2)
        return (session_id if isinstance(session_id, str) else None), result
    return None, text


def run_claude(
    repo_root: pathlib.Path,
    prompt: str,
    run_dir: pathlib.Path,
    label: str,
    session_id: str | None = None,
    permission_mode: str = "acceptEdits",
    allowed_tools: str = DEFAULT_ALLOWED_TOOLS,
    model: str | None = None,
    effort: str | None = None,
    timeout_sec: int = 1800,
) -> tuple[int, str | None, str]:
    claude_bin = resolve_claude_bin()
    if not claude_bin:
        raise SystemExit("Claude CLI not found. Install Claude Code or set CLAUDE_BIN.")

    prompt_file = run_dir / f"{label}.prompt.md"
    raw_file = run_dir / f"{label}.raw.json"
    stderr_file = run_dir / f"{label}.stderr.log"
    prompt_file.write_text(prompt, encoding="utf-8")

    cmd = [
        claude_bin,
        "-p",
        "--output-format",
        "json",
        "--permission-mode",
        permission_mode,
    ]
    if allowed_tools:
        cmd.extend(["--allowedTools", allowed_tools])
    if session_id:
        cmd.extend(["--resume", session_id])
    if model:
        cmd.extend(["--model", model])
    if effort:
        cmd.extend(["--effort", effort])

    print(f"[claude] Running {label} (resume={bool(session_id)}) ...", flush=True)
    proc = subprocess.run(
        cmd,
        cwd=repo_root,
        input=prompt,
        text=True,
        capture_output=True,
        timeout=timeout_sec,
    )
    raw_file.write_text(proc.stdout, encoding="utf-8")
    stderr_file.write_text(proc.stderr, encoding="utf-8")

    new_session_id, result_text = parse_claude_json(proc.stdout)
    (run_dir / f"{label}.result.md").write_text(result_text, encoding="utf-8")
    if proc.returncode != 0:
        print(f"[claude] {label} exited {proc.returncode}. See {stderr_file}", file=sys.stderr, flush=True)
    return proc.returncode, new_session_id or session_id, result_text


def run_tests(
    repo_root: pathlib.Path,
    test_cmd: str,
    run_dir: pathlib.Path,
    label: str,
    timeout_sec: int = 1800,
) -> tuple[bool, str]:
    log_file = run_dir / f"{label}.log"
    print(f"[test] Running: {test_cmd}", flush=True)
    proc = subprocess.run(
        ["sh", "-lc", test_cmd],
        cwd=repo_root,
        text=True,
        capture_output=True,
        timeout=timeout_sec,
    )
    combined = proc.stdout
    if proc.stderr:
        combined += ("\n" if combined else "") + "--- stderr ---\n" + proc.stderr
    log_file.write_text(combined, encoding="utf-8")
    tail = combined[-MAX_TEST_TAIL_CHARS:]
    if proc.returncode == 0:
        print(f"[test] PASSED ({log_file})", flush=True)
        return True, tail
    print(f"[test] FAILED with exit {proc.returncode} ({log_file})", flush=True)
    return False, tail


def find_blocking_issues(review: dict[str, Any], block_all: bool = False) -> list[dict[str, Any]]:
    blocking: list[dict[str, Any]] = []
    for issue in review.get("issues", []):
        if block_all:
            blocking.append(issue)
            continue
        severity = str(issue.get("severity", "")).lower()
        category = str(issue.get("category", "")).lower()
        if issue.get("blocking") is True:
            blocking.append(issue)
        elif severity in BLOCKING_SEVERITIES and category != "style":
            blocking.append(issue)
    return blocking


def run_codex_review(
    repo_root: pathlib.Path,
    prompt: str,
    run_dir: pathlib.Path,
    label: str,
    schema_path: pathlib.Path = DEFAULT_SCHEMA,
    model: str | None = None,
    effort: str | None = None,
    timeout_sec: int = 900,
) -> tuple[int, dict[str, Any] | None]:
    codex_bin = resolve_codex_bin()
    if not codex_bin:
        raise SystemExit(
            "Codex CLI not found. Checked PATH and "
            + ", ".join(BUNDLED_CODEX_CANDIDATES)
            + ". Set CODEX_BIN to override."
        )

    prompt_file = run_dir / f"{label}.prompt.md"
    output_file = run_dir / f"{label}.json"
    stdout_file = run_dir / f"{label}.stdout.log"
    stderr_file = run_dir / f"{label}.stderr.log"
    prompt_file.write_text(prompt, encoding="utf-8")

    cmd = [
        codex_bin,
        "exec",
        "-C",
        str(repo_root),
        "-s",
        "read-only",
        "--ephemeral",
        "--no-read-memories",
        "--color",
        "never",
        "--output-schema",
        str(schema_path),
        "-o",
        str(output_file),
    ]
    if model:
        cmd.extend(["-m", model])
    if effort:
        cmd.extend(["--effort", effort])
    cmd.append("-")

    print(f"[codex] Running {label} (read-only) ...", flush=True)
    proc = subprocess.run(
        cmd,
        cwd=repo_root,
        input=prompt,
        text=True,
        capture_output=True,
        timeout=timeout_sec,
    )
    stdout_file.write_text(proc.stdout, encoding="utf-8")
    stderr_file.write_text(proc.stderr, encoding="utf-8")

    if proc.returncode != 0:
        print(f"[codex] {label} exited {proc.returncode}. See {stderr_file}", file=sys.stderr, flush=True)
        return proc.returncode, None

    if not output_file.exists():
        print(f"[codex] Missing structured output file {output_file}", file=sys.stderr, flush=True)
        return 1, None

    review = json.loads(output_file.read_text(encoding="utf-8"))
    return 0, review


def print_review_summary(review: dict[str, Any], blocking: list[dict[str, Any]]) -> None:
    print(f"[codex] Verdict: {review.get('verdict')} | Total issues: {len(review.get('issues', []))} | Blocking: {len(blocking)}")
    print(f"[codex] Summary: {review.get('summary', '')}")
    for issue in blocking:
        loc = f"{issue.get('file', '?')}:{issue.get('line', 0)}"
        print(f"  - [{issue.get('id')}] ({issue.get('severity')}/{issue.get('category')}) {loc} — {issue.get('title')}")


def cmd_check(args: argparse.Namespace) -> int:
    repo_root = find_repo_root(pathlib.Path(args.repo) if args.repo else None)
    claude_bin = resolve_claude_bin()
    codex_bin = resolve_codex_bin()
    schema_ok = DEFAULT_SCHEMA.exists()
    print(f"repo_root: {repo_root}")
    print(f"claude_bin: {claude_bin or 'NOT FOUND'}")
    print(f"codex_bin: {codex_bin or 'NOT FOUND'}")
    print(f"schema: {DEFAULT_SCHEMA} ({'ok' if schema_ok else 'MISSING'})")
    if claude_bin:
        v = subprocess.run([claude_bin, "--version"], text=True, capture_output=True)
        print(f"claude_version: {(v.stdout or v.stderr).strip()}")
    if codex_bin:
        v = subprocess.run([codex_bin, "--version"], text=True, capture_output=True)
        lines = [ln for ln in (v.stdout or "").splitlines() if ln.strip()]
        print(f"codex_version: {lines[-1] if lines else v.stderr.strip()}")
    return 0 if (claude_bin and codex_bin and schema_ok) else 1


def cmd_claude_build(args: argparse.Namespace) -> int:
    repo_root = find_repo_root(pathlib.Path(args.repo) if args.repo else None)
    run_dir = make_run_dir(args.state_dir)
    task = load_task(args)
    prompt = build_claude_prompt(task)
    rc, session_id, result_text = run_claude(
        repo_root=repo_root,
        prompt=prompt,
        run_dir=run_dir,
        label="round-0-claude-build",
        permission_mode=args.claude_permission_mode,
        allowed_tools=args.claude_allowed_tools,
        model=args.claude_model,
        effort=args.claude_effort,
    )
    state = load_state(run_dir)
    state.update({"repo_root": str(repo_root), "task": task, "claude_session_id": session_id})
    save_state(run_dir, state)
    print(f"run_dir: {run_dir}")
    print(f"claude_session_id: {session_id or ''}")
    print(result_text)
    return rc


def cmd_test(args: argparse.Namespace) -> int:
    repo_root = find_repo_root(pathlib.Path(args.repo) if args.repo else None)
    run_dir = make_run_dir(args.state_dir)
    ok, tail = run_tests(repo_root, args.test_cmd, run_dir, args.label)
    if not ok:
        print(tail, file=sys.stderr)
    print(f"run_dir: {run_dir}")
    return 0 if ok else 1


def cmd_codex_review(args: argparse.Namespace) -> int:
    repo_root = find_repo_root(pathlib.Path(args.repo) if args.repo else None)
    run_dir = make_run_dir(args.state_dir)
    state = load_state(run_dir)
    task = args.task or state.get("task")
    status, diff, untracked = collect_diff_context(repo_root, args.base)
    if not status and not diff.strip() and not untracked:
        print("[codex] Working tree has no changes to review.")
        return 0
    prompt = build_codex_review_prompt(
        repo_root=repo_root,
        task=task,
        base_ref=args.base,
        status=status,
        diff=diff,
        untracked=untracked,
        round_num=args.round,
        test_cmd=args.test_cmd,
        test_passed=None if args.test_status == "unknown" else (args.test_status == "passed"),
        prior_review=None,
    )
    label = f"round-{args.round}-codex-review"
    rc, review = run_codex_review(
        repo_root=repo_root,
        prompt=prompt,
        run_dir=run_dir,
        label=label,
        model=args.codex_model,
        effort=args.codex_effort,
    )
    if rc != 0 or review is None:
        return rc or 1
    blocking = find_blocking_issues(review, block_all=args.block_all)
    state["last_review_file"] = str(run_dir / f"{label}.json")
    save_state(run_dir, state)
    print(f"run_dir: {run_dir}")
    print_review_summary(review, blocking)
    approved = review.get("verdict") == "approve" and not blocking and review.get("blocking_count", 0) == 0
    return 0 if approved else 2


def cmd_claude_fix(args: argparse.Namespace) -> int:
    repo_root = find_repo_root(pathlib.Path(args.repo) if args.repo else None)
    run_dir = make_run_dir(args.state_dir)
    state = load_state(run_dir)
    review_path = pathlib.Path(args.review_file or state.get("last_review_file", ""))
    review = json.loads(review_path.read_text(encoding="utf-8")) if review_path.is_file() else None
    blocking = find_blocking_issues(review, block_all=args.block_all) if review else []
    test_failure = pathlib.Path(args.test_failure_file).read_text(encoding="utf-8") if args.test_failure_file else None
    if not blocking and not test_failure:
        print("[claude] No blocking findings or test failure provided; nothing to fix.")
        return 0
    prompt = build_claude_fix_prompt(args.round, test_failure, review, blocking)
    session_id = args.session_id or state.get("claude_session_id")
    rc, new_session_id, result_text = run_claude(
        repo_root=repo_root,
        prompt=prompt,
        run_dir=run_dir,
        label=f"round-{args.round}-claude-fix",
        session_id=session_id,
        permission_mode=args.claude_permission_mode,
        allowed_tools=args.claude_allowed_tools,
        model=args.claude_model,
        effort=args.claude_effort,
    )
    state["claude_session_id"] = new_session_id
    save_state(run_dir, state)
    print(f"run_dir: {run_dir}")
    print(f"claude_session_id: {new_session_id or ''}")
    print(result_text)
    return rc


def cmd_run(args: argparse.Namespace) -> int:
    repo_root = find_repo_root(pathlib.Path(args.repo) if args.repo else None)
    run_dir = make_run_dir(args.state_dir)
    task = load_task(args) if (args.task or args.task_file) else ""
    if not args.skip_initial_build and not task:
        raise SystemExit("Provide --task / --task-file, or use --skip-initial-build to review existing changes.")

    state: dict[str, Any] = {
        "repo_root": str(repo_root),
        "task": task,
        "base": args.base,
        "max_rounds": args.max_rounds,
        "test_cmd": args.test_cmd,
        "claude_session_id": args.session_id,
    }
    save_state(run_dir, state)

    print(f"[loop] repo={repo_root}")
    print(f"[loop] run_dir={run_dir}")
    print(f"[loop] max_rounds={args.max_rounds} | base={args.base} | test_cmd={args.test_cmd or '(disabled)'}")

    session_id: str | None = args.session_id
    if not args.skip_initial_build:
        rc, session_id, _ = run_claude(
            repo_root=repo_root,
            prompt=build_claude_prompt(task),
            run_dir=run_dir,
            label="round-0-claude-build",
            session_id=session_id,
            permission_mode=args.claude_permission_mode,
            allowed_tools=args.claude_allowed_tools,
            model=args.claude_model,
            effort=args.claude_effort,
        )
        state["claude_session_id"] = session_id
        save_state(run_dir, state)
        if rc != 0:
            print(f"[loop] Initial Claude build failed (exit {rc}). Logs in {run_dir}")
            return rc

    prior_review: dict[str, Any] | None = None
    for round_num in range(1, args.max_rounds + 1):
        print(f"\n=== Round {round_num}/{args.max_rounds} ===", flush=True)
        test_passed: bool | None = None
        test_tail = ""
        if args.test_cmd:
            test_passed, test_tail = run_tests(repo_root, args.test_cmd, run_dir, f"round-{round_num}-test")
            if not test_passed:
                if round_num == args.max_rounds:
                    print(f"[loop] STOPPED: tests still failing on round {round_num}. Logs in {run_dir}")
                    return 2
                rc, session_id, _ = run_claude(
                    repo_root=repo_root,
                    prompt=build_claude_fix_prompt(round_num, test_tail, None, []),
                    run_dir=run_dir,
                    label=f"round-{round_num}-claude-fix-tests",
                    session_id=session_id,
                    permission_mode=args.claude_permission_mode,
                    allowed_tools=args.claude_allowed_tools,
                    model=args.claude_model,
                    effort=args.claude_effort,
                )
                state["claude_session_id"] = session_id
                save_state(run_dir, state)
                if rc != 0:
                    print(f"[loop] Claude fix failed (exit {rc}). Logs in {run_dir}")
                    return rc
                continue

        status, diff, untracked = collect_diff_context(repo_root, args.base)
        if not status and not diff.strip() and not untracked:
            print("[loop] No uncommitted changes found to review.")
            return 0

        review_prompt = build_codex_review_prompt(
            repo_root=repo_root,
            task=task or None,
            base_ref=args.base,
            status=status,
            diff=diff,
            untracked=untracked,
            round_num=round_num,
            test_cmd=args.test_cmd,
            test_passed=test_passed,
            prior_review=prior_review,
        )
        rc, review = run_codex_review(
            repo_root=repo_root,
            prompt=review_prompt,
            run_dir=run_dir,
            label=f"round-{round_num}-codex-review",
            model=args.codex_model,
            effort=args.codex_effort,
        )
        if rc != 0 or review is None:
            print(f"[loop] Codex review failed (exit {rc}). Logs in {run_dir}")
            return rc or 1

        blocking = find_blocking_issues(review, block_all=args.block_all)
        print_review_summary(review, blocking)
        state["last_review_file"] = str(run_dir / f"round-{round_num}-codex-review.json")
        state["last_round"] = round_num
        save_state(run_dir, state)

        approved = (
            review.get("verdict") == "approve"
            and not blocking
            and review.get("blocking_count", 0) == 0
        )
        if approved:
            print(f"\n[loop] READY FOR COMMIT APPROVAL after round {round_num}.")
            print(f"[loop] No commit was made. Artifacts: {run_dir}")
            return 0

        if round_num == args.max_rounds:
            print(f"\n[loop] STOPPED after {round_num} rounds with {len(blocking)} blocking finding(s).")
            print(f"[loop] Inspect artifacts before deciding next step: {run_dir}")
            return 2

        rc, session_id, _ = run_claude(
            repo_root=repo_root,
            prompt=build_claude_fix_prompt(round_num, None, review, blocking),
            run_dir=run_dir,
            label=f"round-{round_num}-claude-fix",
            session_id=session_id,
            permission_mode=args.claude_permission_mode,
            allowed_tools=args.claude_allowed_tools,
            model=args.claude_model,
            effort=args.claude_effort,
        )
        state["claude_session_id"] = session_id
        save_state(run_dir, state)
        prior_review = review
        if rc != 0:
            print(f"[loop] Claude fix failed (exit {rc}). Logs in {run_dir}")
            return rc

    return 2


def add_common_args(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--repo", help="Repository path (defaults to git root of cwd).")
    parser.add_argument("--state-dir", help="Directory for logs/state (defaults to /tmp/puma-review-loop/<timestamp>).")


def add_claude_args(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--claude-permission-mode", default=os.environ.get("CLAUDE_PERMISSION_MODE", "acceptEdits"))
    parser.add_argument("--claude-allowed-tools", default=os.environ.get("CLAUDE_ALLOWED_TOOLS", DEFAULT_ALLOWED_TOOLS))
    parser.add_argument("--claude-model", default=os.environ.get("CLAUDE_MODEL"))
    parser.add_argument("--claude-effort", default=os.environ.get("CLAUDE_EFFORT"))


def add_codex_args(parser: argparse.ArgumentParser) -> None:
    parser.add_argument("--codex-model", default=os.environ.get("CODEX_MODEL"))
    parser.add_argument("--codex-effort", default=os.environ.get("CODEX_EFFORT"))
    parser.add_argument("--block-all", action="store_true", help="Treat every finding (including nits/low) as blocking.")


def build_parser() -> argparse.ArgumentParser:
    parser = argparse.ArgumentParser(description="Claude -> Test -> Codex pre-commit review loop coordinator.")
    sub = parser.add_subparsers(dest="command", required=True)

    p_check = sub.add_parser("check", help="Verify Claude CLI, Codex CLI, and schema availability.")
    add_common_args(p_check)
    p_check.set_defaults(func=cmd_check)

    p_run = sub.add_parser("run", help="Run the full Claude -> Test -> Codex loop until approved or max rounds.")
    add_common_args(p_run)
    add_claude_args(p_run)
    add_codex_args(p_run)
    p_run.add_argument("--task", help="Task prompt for Claude.")
    p_run.add_argument("--task-file", help="Path to a file containing the task prompt.")
    p_run.add_argument("--skip-initial-build", action="store_true", help="Skip round-0 Claude build; review current diff first.")
    p_run.add_argument("--session-id", help="Resume an existing Claude session ID.")
    p_run.add_argument("--base", default="HEAD", help="Git ref for diff comparison (default: HEAD).")
    p_run.add_argument("--test-cmd", default="./gradlew build", help="Test command run before Codex review (empty to skip).")
    p_run.add_argument("--max-rounds", type=int, default=3, help="Maximum review/fix rounds (default: 3).")
    p_run.set_defaults(func=cmd_run)

    p_build = sub.add_parser("claude-build", help="Run only the initial Claude build step.")
    add_common_args(p_build)
    add_claude_args(p_build)
    p_build.add_argument("--task", help="Task prompt for Claude.")
    p_build.add_argument("--task-file", help="Path to a file containing the task prompt.")
    p_build.set_defaults(func=cmd_claude_build)

    p_test = sub.add_parser("test", help="Run only the test step.")
    add_common_args(p_test)
    p_test.add_argument("--test-cmd", default="./gradlew build")
    p_test.add_argument("--label", default="manual-test")
    p_test.set_defaults(func=cmd_test)

    p_review = sub.add_parser("codex-review", help="Run only the read-only Codex review step.")
    add_common_args(p_review)
    add_codex_args(p_review)
    p_review.add_argument("--task", help="Optional task description.")
    p_review.add_argument("--base", default="HEAD")
    p_review.add_argument("--round", type=int, default=1)
    p_review.add_argument("--test-cmd", default="./gradlew build")
    p_review.add_argument("--test-status", choices=("unknown", "passed", "failed"), default="unknown")
    p_review.set_defaults(func=cmd_codex_review)

    p_fix = sub.add_parser("claude-fix", help="Send Codex findings or test failure back to Claude.")
    add_common_args(p_fix)
    add_claude_args(p_fix)
    p_fix.add_argument("--round", type=int, default=1)
    p_fix.add_argument("--session-id", help="Claude session ID to resume.")
    p_fix.add_argument("--review-file", help="Path to Codex review JSON file.")
    p_fix.add_argument("--test-failure-file", help="Path to test failure log excerpt.")
    p_fix.add_argument("--block-all", action="store_true")
    p_fix.set_defaults(func=cmd_claude_fix)

    return parser


def main() -> int:
    parser = build_parser()
    args = parser.parse_args()
    return args.func(args)


if __name__ == "__main__":
    raise SystemExit(main())
