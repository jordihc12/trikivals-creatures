#!/usr/bin/env python3
"""
check_models.py - validate every Blockbench model of the mod, and fix what can be fixed.

Each .bbmodel in external_res/blockbench is checked against external_res/blockbench/models.json:
  ERROR   the game would break, or would not show what Blockbench shows, or a rule that is always
          applied was skipped (rotated cubes not moved to groups, Java model or block JSON out of
          sync with the .bbmodel, UVs the game can't show, model not listed...). Blocks a commit.
  WARNING works, but could be better (face budget, texture size, model format). Can be approved
          as intended with --accept, so it stops being reported.

Usage (from anywhere; paths come from models.json):
  python check_models.py                  report only (default)
  python check_models.py --fix            fix the errors that can be fixed, then report again:
                                          group_rotations.py on the .bbmodel, then the Java model
                                          (created from a template if missing) or the block JSON files
  python check_models.py --accept MODEL.bbmodel --note "why"
                                          approve MODEL's current warnings (faces, texture, format)
  python check_models.py --markdown       report as Markdown (CI summary)
  python check_models.py --hook           Claude Code PreToolUse hook (reads the hook JSON on stdin)
Exit code: 0 = clean, 1 = warnings only, 2 = errors.
Only ever run --fix after the person in charge said yes: it rewrites .bbmodel, Java and JSON files.
"""
import json
import os
import re
import subprocess
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
sys.path.insert(0, HERE)
import bbmodel_to_block  # noqa: E402
import bbmodel_to_java  # noqa: E402
import group_rotations  # noqa: E402

BB_DIR = os.path.dirname(HERE)
ROOT = os.path.dirname(os.path.dirname(BB_DIR))
CONFIG = os.path.join(BB_DIR, "models.json")
SCRIPT = "external_res/blockbench/scripts/check_models.py"


def rel(path):
    return os.path.relpath(path, ROOT).replace("\\", "/")


def read(path):
    return open(path, encoding="utf-8", newline="").read()


def nl_of(text):
    return "\r\n" if "\r\n" in text else ("\n" if text else os.linesep)


def write(path, text):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    open(path, "w", encoding="utf-8", newline="").write(text)


class Report:
    def __init__(self):
        self.items = []  # (level, model, message, fixable)

    def add(self, level, model, message, fixable=False):
        self.items.append((level, model, message, fixable))

    def count(self, level):
        return sum(1 for i in self.items if i[0] == level)

    @property
    def status(self):
        return 2 if self.count("ERROR") else (1 if self.count("WARNING") else 0)

    def summary(self):
        e, w = self.count("ERROR"), self.count("WARNING")
        fixable = sum(1 for i in self.items if i[0] == "ERROR" and i[3])
        parts = ["%d error%s" % (e, "" if e == 1 else "s")]
        if e:
            parts[0] += " (%d fixable with --fix)" % fixable
        parts.append("%d warning%s" % (w, "" if w == 1 else "s"))
        return ", ".join(parts)

    def text(self, checked):
        lines = ["Blockbench model check: %d model(s)" % checked]
        order = {"ERROR": 0, "WARNING": 1, "NOTE": 2}
        for level, model, msg, fixable in sorted(self.items, key=lambda i: order[i[0]]):
            lines.append("%-8s %s: %s%s" % (level, model, msg, " [fixable]" if fixable else ""))
        lines.append("Result: " + self.summary())
        return "\n".join(lines)

    def markdown(self, checked):
        icon = {"ERROR": "\u274c Error", "WARNING": "\u26a0\ufe0f Warning", "NOTE": "\u2139\ufe0f Note"}
        out = ["## Blockbench models", "", "%d model(s) checked. **%s**" % (checked, self.summary()), ""]
        if self.items:
            out += ["| Level | Model | Finding | Fix |", "|---|---|---|---|"]
            order = {"ERROR": 0, "WARNING": 1, "NOTE": 2}
            for level, model, msg, fixable in sorted(self.items, key=lambda i: order[i[0]]):
                out.append("| %s | `%s` | %s | %s |" % (icon[level], model, msg.replace("|", "\\|"),
                                                       "--fix" if fixable else ""))
            if self.count("ERROR"):
                out += ["", "To fix the fixable errors: run `python %s --fix` (in a Claude session, after "
                        "saying yes), or the **Fix Blockbench models** workflow in the Actions tab." % SCRIPT]
        return "\n".join(out) + "\n"


def load_config():
    cfg = json.load(open(CONFIG, encoding="utf-8"))
    cfg.setdefault("budgets", {"group": 300, "single": 1000})
    cfg.setdefault("max_texture_size", 128)
    cfg.setdefault("models", {})
    return cfg


def texture_findings(name, data, entry, cfg, rep):
    limit = cfg["max_texture_size"]
    big = [(t.get("name", "?"), int(t.get("width", 0)), int(t.get("height", 0))) for t in data.get("textures", [])
           if max(int(t.get("width", 0)), int(t.get("height", 0))) > limit]
    if not big:
        return 0
    size = max(max(w, h) for _, w, h in big)
    accepted = entry.get("accept", {}).get("texture")
    desc = ", ".join("%s %dx%d" % b for b in big)
    if accepted and size <= accepted:
        rep.add("NOTE", name, "texture over %dx%d accepted up to %d (%s)" % (limit, limit, accepted, desc))
    else:
        rep.add("WARNING", name, "texture over the %dx%d limit: %s%s" % (
            limit, limit, desc, " (accepted up to %d)" % accepted if accepted else ""))
    return size


def check_entity(name, data, raw, entry, cfg, rep, plan):
    fmt = data.get("meta", {}).get("model_format")
    if fmt != "free":
        if entry.get("accept", {}).get("format") == fmt:
            rep.add("NOTE", name, 'saved as "%s", accepted' % fmt)
        else:
            rep.add("WARNING", name, 'saved as "%s"; convert it to Generic Model in Blockbench '
                                     '(File > Convert Project)' % fmt)

    out, created, _root, worst = group_rotations.analyze(data)  # root cubes: reported by bbmodel_to_java
    model = data
    if worst > group_rotations.EPS:
        rep.add("ERROR", name, "group_rotations.py would move cubes (%.2e px); report this as a script bug" % worst)
    elif created:
        rep.add("ERROR", name, "%d set(s) of rotated cubes not moved to groups (group_rotations.py)" % created, True)
        plan.append(("bbmodel", os.path.join(BB_DIR, name), group_rotations.dump(raw, out),
                     "moved rotated cubes into %d new group(s)" % created))
        model = out

    java = entry.get("java")
    if not java:
        rep.add("ERROR", name, 'no "java" path in models.json')
        return
    java_path = os.path.join(ROOT, java)
    exists = os.path.exists(java_path)
    src = read(java_path) if exists else bbmodel_to_java.new_class(java, name).replace("\n", os.linesep)
    r = bbmodel_to_java.generate(model, src)
    for e in r["errors"]:
        rep.add("ERROR", name, e)
    for w in r["warnings"]:
        rep.add("WARNING", name, w)
    if not r["errors"]:
        if not exists:
            rep.add("ERROR", name, "Java model %s is missing (--fix creates it from a template)" % java, True)
            plan.append(("java", java_path, r["new"], "created %s" % java))
        elif r["changed"]:
            what = "out of date once the rotations are moved" if created else "out of sync with the .bbmodel"
            rep.add("ERROR", name, "Java model %s is %s" % (os.path.basename(java), what), True)
            plan.append(("java", java_path, r["new"], "regenerated getTexturedModelData() in %s" % java))

    budget_kind = entry.get("budget")
    budget = cfg["budgets"].get(budget_kind)
    if budget is None:
        rep.add("ERROR", name, 'no valid "budget" in models.json (group or single)')
    else:
        faces = r["faces_kept"]
        accepted = entry.get("accept", {}).get("faces")
        label = "%s mob" % budget_kind
        if faces > budget:
            if accepted and faces <= accepted:
                rep.add("NOTE", name, "%d faces, over the %s budget of %d, accepted up to %d" % (faces, label, budget, accepted))
            else:
                rep.add("WARNING", name, "%d faces, budget %d (%s): %d over%s" % (
                    faces, budget, label, faces - budget, " (accepted up to %d)" % accepted if accepted else ""))
    texture_findings(name, data, entry, cfg, rep)


def check_block(name, data, entry, cfg, rep, plan):
    outputs = entry.get("outputs") or []
    if not outputs:
        rep.add("ERROR", name, 'no "outputs" in models.json')
    for o in outputs:
        path = os.path.join(ROOT, o["json"])
        model, errors, warnings = bbmodel_to_block.generate(data, o.get("cubes"), o.get("key", "all"))
        short = os.path.basename(o["json"])
        for e in errors:
            rep.add("ERROR", name, "%s: %s" % (short, e))
        for w in warnings:
            rep.add("WARNING", name, "%s: %s" % (short, w))
        if errors:
            continue
        if not os.path.exists(path):
            rep.add("ERROR", name, "%s is missing" % o["json"], True)
            plan.append(("json", path, bbmodel_to_block.render(model, os.linesep), "created %s" % o["json"]))
        elif not bbmodel_to_block.in_sync(model, path):
            rep.add("ERROR", name, "%s out of sync with the .bbmodel" % short, True)
            plan.append(("json", path, bbmodel_to_block.render(model, nl_of(read(path))), "regenerated %s" % o["json"]))
    texture_findings(name, data, entry, cfg, rep)


def run_checks(cfg):
    rep, plan, checked = Report(), [], 0
    models = cfg["models"]
    files = sorted(f for f in os.listdir(BB_DIR) if f.endswith(".bbmodel"))
    targets = {}
    for name, entry in models.items():
        for t in [entry.get("java")] + [o.get("json") for o in entry.get("outputs", [])]:
            if t:
                if t in targets:
                    rep.add("ERROR", name, "writes %s, like %s" % (t, targets[t]))
                targets[t] = name
    for name in files:
        if name not in models:
            stem = os.path.splitext(name)[0]
            suggestion = ('"%s": {"type": "entity", "java": "trikivals-creatures/src/main/java/com/jordi/'
                          'trikivalscreatures/entity/%s/render/%sModel.java", "budget": "group"}'
                          % (name, stem.lower(), stem[:1].upper() + stem[1:]))
            rep.add("ERROR", name, "not listed in models.json; add an entry, e.g. %s" % suggestion)
    for name, entry in models.items():
        path = os.path.join(BB_DIR, name)
        if entry.get("pending"):
            if os.path.exists(path):
                rep.add("WARNING", name, 'is marked "pending" in models.json: remove "pending" so it is checked')
            continue
        if not os.path.exists(path):
            rep.add("ERROR", name, "listed in models.json but the file is missing")
            continue
        checked += 1
        try:
            raw = read(path)
            data = json.loads(raw)
        except (OSError, ValueError) as ex:
            rep.add("ERROR", name, "can't be read: %s" % ex)
            continue
        kind = entry.get("type")
        if kind == "entity":
            check_entity(name, data, raw, entry, cfg, rep, plan)
        elif kind == "block":
            check_block(name, data, entry, cfg, rep, plan)
        else:
            rep.add("ERROR", name, 'unknown "type" in models.json (entity or block)')
    return rep, plan, checked


def fix(cfg):
    rep, plan, _ = run_checks(cfg)
    done = []
    for kind, path, text, what in plan:
        if kind != "bbmodel" and os.path.exists(path) and read(path) == text:
            continue
        write(path, text)
        done.append(what)
    return done


def accept(cfg, name, note):
    entry = cfg["models"].get(name)
    if not entry:
        print("%s is not in models.json" % name)
        return 2
    rep, _, _ = run_checks(cfg)
    warnings = [m for lvl, mdl, m, _ in rep.items if lvl == "WARNING" and mdl == name]
    if not warnings:
        print("%s has no warnings to accept." % name)
        return 0
    acc = entry.setdefault("accept", {})
    path = os.path.join(BB_DIR, name)
    data = json.load(open(path, encoding="utf-8"))
    for w in warnings:
        m = re.match(r"(\d+) faces, budget", w)
        if m:
            acc["faces"] = int(m.group(1))
        elif w.startswith("texture over"):
            acc["texture"] = max(max(int(t.get("width", 0)), int(t.get("height", 0))) for t in data["textures"])
        elif w.startswith("saved as"):
            acc["format"] = data.get("meta", {}).get("model_format")
        else:
            print("Can't be accepted (fix it in Blockbench):", w)
    if note:
        acc["note"] = note
    if not acc:
        entry.pop("accept")
    raw = read(CONFIG)
    write(CONFIG, json.dumps(cfg, indent=2, ensure_ascii=False).replace("\n", nl_of(raw)) + nl_of(raw))
    print("Accepted for %s: %s" % (name, json.dumps(acc, ensure_ascii=False)))
    return 0


def changed_model_files():
    """Model-related files that are modified, staged or new in git."""
    try:
        out = subprocess.run(["git", "status", "--porcelain", "-uall"], cwd=ROOT, capture_output=True,
                             text=True, timeout=30).stdout
    except (OSError, subprocess.SubprocessError):
        return ["(git status failed)"]
    cfg_targets = set()
    try:
        for e in load_config()["models"].values():
            cfg_targets.add(e.get("java"))
            cfg_targets.update(o.get("json") for o in e.get("outputs", []))
    except (OSError, ValueError):
        pass
    hits = []
    for line in out.splitlines():
        path = line[3:].split(" -> ")[-1].strip().strip('"')
        if (path.startswith("external_res/blockbench/") or path in cfg_targets
                or "/models/block/" in path or re.search(r"/render/\w*Model\.java$", path)):
            hits.append(path)
    return hits


def hook():
    try:
        event = json.load(sys.stdin)
    except ValueError:
        return 0
    cmd = event.get("tool_input", {}).get("command", "")
    if not re.search(r"\bgit\b[^;&|\n]*\bcommit\b", cmd):
        return 0
    if not changed_model_files():
        return 0
    try:
        cfg = load_config()
        rep, _, checked = run_checks(cfg)
        text = rep.text(checked)
    except Exception as ex:  # never let a script bug pass silently
        rep, text = None, "check_models.py failed: %r" % ex
    if rep is not None and rep.status == 0:
        return 0
    if rep is None or rep.status == 2:
        decision = "deny"
        reason = (text + "\n\nCommit blocked by the Blockbench model check. Show this report to the user and "
                  "ask whether to fix the fixable errors with `python %s --fix`. Run --fix only after a clear "
                  "yes. Errors that are not fixable must be fixed in Blockbench. Then commit again." % SCRIPT)
    else:
        decision = "ask"
        reason = (text + "\n\nWarnings only: the commit is allowed. Commit anyway? (To silence a warning that "
                  "is intended: check_models.py --accept MODEL.bbmodel --note \"why\".)")
    print(json.dumps({"hookSpecificOutput": {"hookEventName": "PreToolUse", "permissionDecision": decision,
                                             "permissionDecisionReason": reason}}))
    return 0


def main(argv):
    if "--hook" in argv:
        return hook()
    if "--help" in argv or "-h" in argv:
        print(__doc__)
        return 0
    cfg = load_config()
    if "--accept" in argv:
        i = argv.index("--accept")
        if i + 1 >= len(argv):
            print("Usage: check_models.py --accept MODEL.bbmodel --note \"why\"")
            return 2
        note = argv[argv.index("--note") + 1] if "--note" in argv and argv.index("--note") + 1 < len(argv) else None
        return accept(cfg, argv[i + 1], note)
    done = []
    if "--fix" in argv:
        done = fix(cfg)
    rep, _, checked = run_checks(cfg)
    if "--markdown" in argv:
        text = rep.markdown(checked)
        if done:
            text += "\n### Fixed\n" + "".join("- %s\n" % d for d in done)
        sys.stdout.write(text)
    else:
        if "--fix" in argv:
            print("Fixed:" if done else "Nothing fixed.")
            for d in done:
                print("  - " + d)
            print()
        print(rep.text(checked))
    return rep.status


if __name__ == "__main__":
    sys.exit(main(sys.argv))
