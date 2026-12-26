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
Versions look like X.Y.Z-<minecraft version> (e.g. 2.0.0-1.21.11).

Two mods are released separately (see COMPONENTS): TrikiVals Creatures (tags v<version>, branches release/v<version>)
and TrikiVals Region Spawning (tags region-spawning-v<version>, branches release/region-spawning-v<version>).
version, notes and has-section take "region-spawning" as a last argument for the second one.
0.0.0 means "not released yet".
"""
import os
import re
import subprocess
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.dirname(os.path.abspath(__file__))))
GRADLE = "trikivals-creatures/gradle.properties"
COMPONENTS = {
    "creatures": {
        "name": "TrikiVals Creatures",
        "property": "mod_version",
        "changelogs": ["CHANGELOG.md", "CHANGELOG.es.md"],
        "tag": "v",
        "sources": ("trikivals-creatures/src/", "external_res/blockbench/"),
    },
    "region-spawning": {
        "name": "TrikiVals Region Spawning",
        "property": "region_spawning_version",
        "changelogs": ["trikivals-creatures/region-spawning/CHANGELOG.md",
                       "trikivals-creatures/region-spawning/CHANGELOG.es.md"],
        "tag": "region-spawning-v",
        "sources": ("trikivals-creatures/region-spawning/src/main/",),
    },
}
VERSION_RE = re.compile(r"^(\d+)\.(\d+)\.(\d+)(?:-(.+))?$")


def git(*args):
    return subprocess.run(["git", *args], cwd=ROOT, capture_output=True, text=True).stdout


def summary(text):
    path = os.environ.get("GITHUB_STEP_SUMMARY")
    if path:
        with open(path, "a", encoding="utf-8") as f:
            f.write(text + "\n")
    print(text)


def mod_version(ref=None, component="creatures"):
    text = git("show", "%s:%s" % (ref, GRADLE)) if ref else open(os.path.join(ROOT, GRADLE), encoding="utf-8").read()
    m = re.search(r"^%s=(.+)$" % COMPONENTS[component]["property"], text, re.M)
    return m.group(1).strip() if m else None


def unreleased(version):
    """True for the 0.0.0 placeholder of a mod that has never been released."""
    return parse(version) == (0, 0, 0)


def parse(v):
    m = VERSION_RE.match(v or "")
    return (int(m.group(1)), int(m.group(2)), int(m.group(3))) if m else None


def mc_of(v):
    """The Minecraft part of a version ('1.21.11' in '2.0.1-1.21.11'), or None."""
    m = VERSION_RE.match(v or "")
    return m.group(4) if m else None


def latest_release(mc, component="creatures"):
    """Newest released version (from the component's tags) for this Minecraft version, or None."""
    prefix = COMPONENTS[component]["tag"]
    found = []
    for tag in git("tag", "-l", prefix + "*").split():
        v = tag[len(prefix):]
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


def notes(version, component="creatures"):
    info = COMPONENTS[component]
    en, es = section(info["changelogs"][0], version), section(info["changelogs"][1], version)
    parts = []
    if en:
        parts.append(en)
    if es:
        parts.append("---\n\n### Español\n\n" + es)
    if not parts:
        parts.append("%s %s." % (info["name"], version))
    return "\n\n".join(parts) + "\n"


def component_problems(component, base, head, branch):
    """Why this branch may not merge with this version of one mod (empty list = OK)."""
    info = COMPONENTS[component]
    prefix, prop = info["tag"], info["property"]
    release_prefix = "release/" + prefix
    if branch.startswith(release_prefix):
        problems = []
        if not parse(head):
            return ["`%s` is not a version like 2.0.0-1.21.11." % head]
        if parse(base) and parse(head) <= parse(base):
            problems.append("A release must raise `%s` above main's (%s)." % (prop, base))
        if branch != release_prefix + head:
            problems.append("The branch must be called `%s%s`." % (release_prefix, head))
        if git("tag", "-l", prefix + head).strip():
            problems.append("Tag `%s%s` already exists: pick the next version." % (prefix, head))
        for c in info["changelogs"]:
            if not section(c, head):
                problems.append("%s has no `## [%s]` section." % (c, head))
        return problems
    if head == base or (base is None and unreleased(head)):
        return []
    if branch.startswith("fix/"):
        return fix_release_problems(base, head, component)
    return ["`%s` only changes in its release pull requests (`%s...` branches) or, for the next patch, in fix "
            "pull requests (`fix/...`). Set it back to `%s`." % (prop, release_prefix, base)]


def version_check(base_ref, branch):
    ok = True
    lines = ["## Version check", ""]
    if branch.startswith("release/") and not any(branch.startswith("release/" + i["tag"]) for i in COMPONENTS.values()):
        ok = False
        lines.append("- \u274c A release branch is called `release/v<version>` or "
                     "`release/region-spawning-v<version>`.")
    for component, info in COMPONENTS.items():
        base, head = mod_version(base_ref, component), mod_version(None, component)
        lines.append("%s: main `%s` \u00b7 this branch `%s`" % (info["name"], base, head))
        problems = component_problems(component, base, head, branch)
        if problems:
            ok = False
            lines.extend("- \u274c " + p for p in problems)
        elif branch.startswith("fix/") and head != base:
            lines.append("Patch release from a fix branch: `%s%s` will be published when this is merged."
                         % (info["tag"], head))
    lines.append("" if not ok else "\u2705 OK")
    summary("\n".join(lines))
    return 0 if ok else 1


def fix_release_problems(base, head, component="creatures"):
    """Why a fix branch may not release HEAD (empty list = it may).

    A fix branch may publish a patch release: exactly the next Z after the newest release tag for the same
    Minecraft version, with a section in both changelogs, an unused tag, and nothing else waiting under
    Unreleased (the branch is up to date with main, so any unreleased work on main would show there;
    a patch must not ship it).
    """
    info = COMPONENTS[component]
    if not parse(head):
        return ["`%s` is not a version like 2.0.1-1.21.11." % head]
    problems = []
    mc = mc_of(head)
    if mc != mc_of(base):
        problems.append("A fix release can't change the Minecraft version (`%s` on main). "
                        "Use a release branch." % mc_of(base))
    last = latest_release(mc, component) or base
    if parse(last):
        x, y, z = parse(last)
        expected = "%d.%d.%d-%s" % (x, y, z + 1, mc) if mc else "%d.%d.%d" % (x, y, z + 1)
        if head != expected:
            problems.append("A fix branch can only release the next patch after `%s`: `%s`. "
                            "For a bigger change use a release branch." % (last, expected))
    if git("tag", "-l", info["tag"] + head).strip():
        problems.append("Tag `%s%s` already exists: pick the next version." % (info["tag"], head))
    for c in info["changelogs"]:
        if not section(c, head):
            problems.append("%s has no `## [%s]` section." % (c, head))
        if section(c, "Unreleased"):
            problems.append("%s still has lines under `## [Unreleased]`: other work is waiting to be released, "
                            "so this can't be a patch. Move this fix's lines under `## [%s]`, or release "
                            "everything with a release branch." % (c, head))
    return problems


def changelog_check(base_ref, branch):
    if branch.startswith("release/"):
        summary("## Changelog check\n\nRelease pull request: nothing to check.")
        return 0
    changed = git("diff", "--name-only", "%s...HEAD" % base_ref).split()
    lines = ["## Changelog check", ""]
    ok = True
    for info in COMPONENTS.values():
        if not any(p.startswith(info["sources"]) for p in changed):
            continue
        touched = [c for c in info["changelogs"] if c in changed]
        if len(touched) == 2:
            continue
        ok = False
        if not touched:
            message = ("%s changed but neither of its changelogs did: add a line under Unreleased in %s "
                       "(unless players won't notice)." % (info["name"], " and ".join(info["changelogs"])))
        else:
            message = "Only %s changed: add the same line to the other language." % touched[0]
        lines.append("\u26a0\ufe0f " + message)
        print("::warning::" + message)
    if ok:
        lines.append("\u2705 OK")
    summary("\n".join(lines))
    return 0


def main(argv):
    if len(argv) < 2:
        print(__doc__)
        return 2
    cmd = argv[1]
    args = argv[2:]
    component = "creatures"
    if args and args[-1] in COMPONENTS:
        component = args.pop()
    if cmd == "version":
        print(mod_version(args[0] if args else None, component) or "")
        return 0
    if cmd == "notes":
        sys.stdout.write(notes(args[0], component))
        return 0
    if cmd == "has-section":
        return 0 if all(section(c, args[0]) for c in COMPONENTS[component]["changelogs"]) else 1
    if cmd == "version-check":
        return version_check(argv[2], argv[3])
    if cmd == "changelog-check":
        return changelog_check(argv[2], argv[3])
    print(__doc__)
    return 2


if __name__ == "__main__":
    sys.exit(main(sys.argv))
