#!/usr/bin/env python3
"""
release_tools.py - helpers for the release workflows (no dependencies).

  python release_tools.py version [REF]          mod_version in gradle.properties (working tree, or at git REF)
  python release_tools.py notes VERSION           release notes: the VERSION section of CHANGELOG.md and CHANGELOG.es.md
  python release_tools.py has-section VERSION     exit 0 if both changelogs have a section for VERSION
  python release_tools.py version-check BASE_REF HEAD_BRANCH
                                                  PR check: release branches must raise the version; fix branches may
                                                  raise it to the next patch only (see fix_release_problems); others
                                                  must not touch it
  python release_tools.py changelog-check BASE_REF HEAD_BRANCH
                                                  PR check (warnings only): mod changes should add a line to both changelogs
Versions look like X.Y.Z-<minecraft version> (e.g. 2.0.0-1.21.11); tags are v + the version.
"""
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
GRADLE = "trikivals-creatures/gradle.properties"
CHANGELOGS = ["CHANGELOG.md", "CHANGELOG.es.md"]
VERSION_RE = re.compile(r"^(\d+)\.(\d+)\.(\d+)(?:-(.+))?$")


def git(*args):
    return subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True).stdout


def summary(text):
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write(text + "\n")
    print(text)


def mod_version(ref=None):
    text = git("show", "%s:%s" % (ref, GRADLE)) if ref else open(os.path.join(ROOT, GRADLE), encoding="utf-8").read()
    m = re.search(r"^mod_version=(.+)$", text, re.M)
    return m.group(1).strip() if m else None


def parse(v):
    m = VERSION_RE.match(v or "")
    return (int(m.group(1)), int(m.group(2)), int(m.group(3))) if m else None


def mc_of(v):
    """The Minecraft part of a version ('1.21.11' in '2.0.1-1.21.11'), or None."""
    m = VERSION_RE.match(v or "")
    return m.group(4) if m else None


def latest_release(mc):
    """Newest released version (from the v* tags) for this Minecraft version, or None."""
    found = []
    for tag in git("tag", "-l", "v*").split():
        v = tag[1:]
        if parse(v) and mc_of(v) == mc:
            found.append(v)
    return max(found, key=parse) if found else None


def section(path, version):
    """Body of the '## [VERSION]' section of a changelog, or None."""
    try:
        text = open(os.path.join(ROOT, path), encoding="utf-8").read().replace("\r\n", "\n")
    except OSError:
        return None
    m = re.search(r"^## \[%s\][^\n]*\n(.*?)(?=^## \[|\Z)" % re.escape(version), text, re.M | re.S)
    return m.group(1).strip() if m else None


def notes(version):
    en, es = section(CHANGELOGS[0], version), section(CHANGELOGS[1], version)
    parts = []
    if en:
        parts.append(en)
    if es:
        parts.append("---\n\n### Español\n\n" + es)
    if not parts:
        parts.append("TrikiVals Creatures %s." % version)
    return "\n\n".join(parts) + "\n"


def version_check(base_ref, branch):
    base, head = mod_version(base_ref), mod_version()
    ok = True
    lines = ["## Version check", "", "main: `%s` · this branch: `%s`" % (base, head), ""]
    if branch.startswith("release/"):
        if not parse(head):
            ok = False
            lines.append("- \u274c `%s` is not a version like 2.0.0-1.21.11." % head)
        elif parse(base) and parse(head) <= parse(base):
            ok = False
            lines.append("- \u274c A release must raise the version above main's (%s)." % base)
        if branch != "release/v%s" % head:
            ok = False
            lines.append("- \u274c The branch must be called `release/v%s`." % head)
        if git("tag", "-l", "v%s" % head).strip():
            ok = False
            lines.append("- \u274c Tag `v%s` already exists: pick the next version." % head)
        for c in CHANGELOGS:
            if not section(c, head):
                ok = False
                lines.append("- \u274c %s has no `## [%s]` section." % (c, head))
    elif branch.startswith("fix/") and head != base:
        problems = fix_release_problems(base, head)
        if problems:
            ok = False
            lines.extend("- \u274c " + p for p in problems)
        else:
            lines.append("Patch release from a fix branch: `v%s` will be published when this is merged." % head)
    elif head != base:
        ok = False
        lines.append("- \u274c The version only changes in release pull requests (`release/v...` branches) "
                     "or, for the next patch, in fix pull requests (`fix/...`). "
                     "Set `mod_version` back to `%s`." % base)
    lines.append("" if not ok else "\u2705 OK")
    summary("\n".join(lines))
    return 0 if ok else 1


def fix_release_problems(base, head):
    """Why a fix branch may not release HEAD (empty list = it may).

    A fix branch may publish a patch release: exactly the next Z after the newest release tag for the same
    Minecraft version, with a section in both changelogs, an unused tag, and nothing else waiting under
    Unreleased (the branch is up to date with main, so any unreleased work on main would show there;
    a patch must not ship it).
    """
    if not parse(head):
        return ["`%s` is not a version like 2.0.1-1.21.11." % head]
    problems = []
    mc = mc_of(head)
    if mc != mc_of(base):
        problems.append("A fix release can't change the Minecraft version (`%s` on main). "
                        "Use a `release/v...` branch." % mc_of(base))
    last = latest_release(mc) or base
    if parse(last):
        x, y, z = parse(last)
        expected = "%d.%d.%d-%s" % (x, y, z + 1, mc) if mc else "%d.%d.%d" % (x, y, z + 1)
        if head != expected:
            problems.append("A fix branch can only release the next patch after `%s`: `%s`. "
                            "For a bigger change use a `release/v...` branch." % (last, expected))
    if git("tag", "-l", "v%s" % head).strip():
        problems.append("Tag `v%s` already exists: pick the next version." % head)
    for c in CHANGELOGS:
        if not section(c, head):
            problems.append("%s has no `## [%s]` section." % (c, head))
        if section(c, "Unreleased"):
            problems.append("%s still has lines under `## [Unreleased]`: other work is waiting to be released, "
                            "so this can't be a patch. Move this fix's lines under `## [%s]`, or release "
                            "everything with a `release/v...` branch." % (c, head))
    return problems


def changelog_check(base_ref, branch):
    if branch.startswith("release/"):
        summary("## Changelog check\n\nRelease pull request: nothing to check.")
        return 0
    changed = git("diff", "--name-only", "%s...HEAD" % base_ref).split()
    touches_mod = any(p.startswith(("trikivals-creatures/src/", "external_res/blockbench/")) for p in changed)
    touched = [c for c in CHANGELOGS if c in changed]
    lines = ["## Changelog check", ""]
    if touches_mod and not touched:
        lines.append("\u26a0\ufe0f The mod changed but neither changelog did: add a line under *Unreleased* "
                     "in CHANGELOG.md and CHANGELOG.es.md (unless players won't notice the change).")
        print("::warning::No changelog line for a change to the mod (CHANGELOG.md and CHANGELOG.es.md).")
    elif touches_mod and len(touched) == 1:
        lines.append("\u26a0\ufe0f Only %s changed: add the same line to the other language." % touched[0])
        print("::warning::Only %s changed; the other language is missing." % touched[0])
    else:
        lines.append("\u2705 OK")
    summary("\n".join(lines))
    return 0


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    cmd = argv[1]
    if cmd == "version":
        print(mod_version(argv[2] if len(argv) > 2 else None) or "")
        return 0
    if cmd == "notes":
        sys.stdout.write(notes(argv[2]))
        return 0
    if cmd == "has-section":
        return 0 if all(section(c, argv[2]) for c in CHANGELOGS) else 1
    if cmd == "version-check":
        return version_check(argv[2], argv[3])
    if cmd == "changelog-check":
        return changelog_check(argv[2], argv[3])
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
