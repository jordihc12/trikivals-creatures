#!/usr/bin/env bash
# SessionStart hook: make sure both `python` and `python3` work in this Claude Code session.
# 1. Tries python, python3 and the Windows launcher (py -3).
# 2. If none works and winget exists (Windows), installs Python 3.12 for the current user (no admin).
# 3. Adds .claude/bin (small shims for the missing name) and the new Python to the session PATH.
# What it prints is shown to Claude as context.

DIR="${CLAUDE_PROJECT_DIR:-$(pwd)}"
BIN="$DIR/.claude/bin"

works() { "$@" -c "import sys; sys.exit(0 if sys.version_info >= (3, 8) else 1)" >/dev/null 2>&1; }

find_python() {
    for c in python python3 "py -3"; do
        # shellcheck disable=SC2086
        if works $c; then echo "$c"; return 0; fi
    done
    return 1
}

add_path() {
    export PATH="$1:$PATH"
    if [ -n "$CLAUDE_ENV_FILE" ]; then
        printf 'export PATH="%s:$PATH"\n' "$1" >> "$CLAUDE_ENV_FILE"
    fi
}

PY="$(find_python)"
INSTALLED=""

if [ -z "$PY" ] && command -v winget >/dev/null 2>&1; then
    echo "Python not found: installing Python 3.12 for this user with winget..."
    winget install -e --id Python.Python.3.12 --scope user --silent \
        --accept-package-agreements --accept-source-agreements >/dev/null 2>&1
    LOCAL="${LOCALAPPDATA:-$HOME/AppData/Local}"
    command -v cygpath >/dev/null 2>&1 && LOCAL="$(cygpath -u "$LOCAL")"
    for d in "$LOCAL"/Programs/Python/Python3*; do
        if [ -x "$d/python.exe" ]; then
            add_path "$d/Scripts"
            add_path "$d"
            INSTALLED="$d"
        fi
    done
    PY="$(find_python)"
fi

if [ -z "$PY" ]; then
    echo "WARNING: Python 3 is not available and could not be installed automatically."
    echo "The Blockbench model check (external_res/blockbench/scripts/check_models.py) can't run, so commits"
    echo "with model changes will be blocked. Tell the user to install Python 3 (https://www.python.org or"
    echo "'winget install Python.Python.3.12') and start a new session."
    exit 0
fi

# Make the missing name work too (an alias would not reach Claude's commands; a shim on PATH does).
mkdir -p "$BIN"
for name in python python3; do
    if ! works "$name"; then
        printf '#!/usr/bin/env bash\nexec %s "$@"\n' "$PY" > "$BIN/$name"
        chmod +x "$BIN/$name"
    fi
done
if [ -n "$(ls -A "$BIN" 2>/dev/null)" ]; then
    add_path "$BIN"
fi

[ -n "$INSTALLED" ] && echo "Python was installed for this user in $INSTALLED."
echo "Python ready: python and python3 both work ($("$PY" --version 2>&1 | head -1))."

# GitHub CLI: Claude opens and merges pull requests with it (see CLAUDE.md, Git workflow).
if ! command -v gh >/dev/null 2>&1; then
    echo "NOTE: the GitHub CLI (gh) is not installed, so Claude can't open or merge pull requests."
    echo "When a branch is finished, tell the user to install it ('winget install GitHub.cli') and run 'gh auth login'."
elif ! gh auth status >/dev/null 2>&1; then
    echo "NOTE: the GitHub CLI (gh) is not logged in. When a branch is finished, tell the user to run 'gh auth login'."
fi
if [ "$TVC_PR_REVIEW" = "1" ]; then
    echo "Review mode is on (TVC_PR_REVIEW=1): open pull requests but don't merge them; give the user the link."
fi
exit 0
