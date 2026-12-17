#!/usr/bin/env bash
# PreToolUse hook (Bash): before `git commit`, run the Blockbench model check if model files changed.
# Errors -> the commit is blocked; warnings only -> the user is asked to confirm. See CLAUDE.md.

DIR="${CLAUDE_PROJECT_DIR:-$(pwd)}"
export PATH="$DIR/.claude/bin:$PATH"
SCRIPT="$DIR/external_res/blockbench/scripts/check_models.py"

for c in python python3 "py -3"; do
    # shellcheck disable=SC2086
    if $c -c "import sys" >/dev/null 2>&1; then
        exec $c "$SCRIPT" --hook
    fi
done

# No Python: only block commits (the check can't run).
INPUT="$(cat)"
if printf '%s' "$INPUT" | grep -Eq 'git[^;&|]*commit'; then
    printf '%s\n' '{"hookSpecificOutput":{"hookEventName":"PreToolUse","permissionDecision":"deny","permissionDecisionReason":"The Blockbench model check needs Python, which is not available in this session. Tell the user to install Python 3 (or start a new session so the setup hook installs it), then commit again."}}'
fi
exit 0
