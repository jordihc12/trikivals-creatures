#!/usr/bin/env bash
# PreToolUse hook (Bash): main is the release branch. Work reaches it only through pull requests.
# Blocks: committing while on main, pushing to main, merging into main locally.
# GitHub's ruleset enforces the same on the server; this stops Claude before it tries.

INPUT="$(cat)"
DIR="${CLAUDE_PROJECT_DIR:-$(pwd)}"
BRANCH="$(git -C "$DIR" rev-parse --abbrev-ref HEAD 2>/dev/null)"

deny() {
    printf '{"hookSpecificOutput":{"hookEventName":"PreToolUse","permissionDecision":"deny","permissionDecisionReason":"%s"}}\n' "$1"
    exit 0
}

# Only look at git commands (the hook JSON has the command as a string).
printf '%s' "$INPUT" | grep -Eq 'git[[:space:]]' || exit 0

MAIN_TOKEN='(^|[[:space:]:+])(refs/heads/)?main([[:space:]\\"]|$)'

if printf '%s' "$INPUT" | grep -Eq 'git[^;&|]*[[:space:]]commit([[:space:]]|\\?"|$)' && [ "$BRANCH" = "main" ]; then
    deny "You are on main, which only changes through pull requests. Create a branch first (git switch -c feature/<name> or fix/<name>, as its own command), then commit there. See CLAUDE.md, Git workflow."
fi

if printf '%s' "$INPUT" | grep -Eq 'git[^;&|]*[[:space:]]push([[:space:]]|\\?"|$)'; then
    if printf '%s' "$INPUT" | grep -Eq "$MAIN_TOKEN" || [ "$BRANCH" = "main" ]; then
        deny "Pushing to main is not allowed: main only changes through pull requests. Push your feature/fix branch and open a pull request (see CLAUDE.md, Git workflow). If you are on main, create a branch first."
    fi
fi

if printf '%s' "$INPUT" | grep -Eq 'git[^;&|]*[[:space:]]merge([[:space:]]|\\?"|$)' && [ "$BRANCH" = "main" ] \
   && ! printf '%s' "$INPUT" | grep -Eq 'merge[[:space:]]+--abort'; then
    deny "Merging into main locally is not allowed: merge through a pull request (gh pr merge). To update a branch with main, switch to that branch and run git merge origin/main there."
fi

exit 0
