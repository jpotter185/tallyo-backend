#!/usr/bin/env python3
"""PreToolUse hook (Bash). In Claude Code cloud sessions only (CLAUDE_CODE_REMOTE=true): refuse pushes to main, force
pushes, and merging PRs. Pushing to main deploys to production; merging is jpotter's call. Work on a branch and open a
PR instead. On the Mac and in CI it allows everything (exit 0)."""
import json
import os
import re
import subprocess
import sys

if os.environ.get("CLAUDE_CODE_REMOTE") != "true":
    sys.exit(0)
try:
    cmd = json.load(sys.stdin).get("tool_input", {}).get("command", "") or ""
except ValueError:
    sys.exit(0)

RULES = [
    (r"\bgit\b[^|;&]*\bpush\b[^|;&]*(\s|:|/)(main|master)(\s|$|[;&|])", "pushing to main (deploys to production)"),
    (r"\bgit\b[^|;&]*\bpush\b[^|;&]*(\s--force\b|\s-f\b|\s--force-with-lease\b|\s\+\S)", "force-pushing"),
    (r"\bgit\b[^|;&]*\bpush\b[^|;&]*\s--(delete|mirror|all)\b", "deleting or mass-pushing branches"),
    (r"\bgh\s+pr\s+merge\b", "merging a PR (jpotter merges)"),
    (r"\bgh\s+api\b.*\bpulls/\d+/merge\b", "merging a PR (jpotter merges)"),
]
if re.search(r"\bgit\b[^|;&]*\bpush\b", cmd):
    # A push without an explicit branch pushes the current one: refuse any push while main is checked out.
    try:
        branch = subprocess.run(["git", "rev-parse", "--abbrev-ref", "HEAD"], capture_output=True, text=True,
                                timeout=5, cwd=os.environ.get("CLAUDE_PROJECT_DIR") or None).stdout.strip()
    except (OSError, subprocess.SubprocessError):
        branch = ""
    if branch in ("main", "master"):
        RULES.insert(0, (r".", "pushing while main is checked out (switch to your session branch first)"))

for pattern, why in RULES:
    if re.search(pattern, cmd):
        print(f"Blocked in cloud sessions: {why}. Push your work to the session branch and open a PR; "
              "jpotter reviews and merges.", file=sys.stderr)
        sys.exit(2)
sys.exit(0)
