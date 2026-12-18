#!/usr/bin/env python3
"""
bbmodel_to_block.py - write a block model JSON (assets/<mod>/models/block/*.json) from a Blockbench
"Java Block/Item" model (.bbmodel).

The JSON is what the game reads; the .bbmodel is the source. The script keeps the layout the mod's
datagen templates use:
  - every face uses one texture key (default "#all"), and "particle" points to it, so datagen can
    fill the texture per block state (ModModelProvider);
  - cube rotations are kept (block JSON can only rotate cubes, one axis, -45 to 45 degrees);
  - faces set to none in Blockbench are left out; face rotation, cullface and tint are kept.
  - --cubes Egg_1,Egg_2 writes only those cubes (used for blocks with one model per count, like the
    Pejelagarto egg templates: 1 egg, 2 eggs...).

Usage:
  python bbmodel_to_block.py MODEL.bbmodel OUT.json [--cubes A,B] [--key all] [--check]
Exit code: 0 = in sync or written, 1 = errors, or changes needed (--check).
"""
import json
import sys

FACE_ORDER = ["north", "east", "south", "west", "up", "down"]
AXES = ["x", "y", "z"]


def num(x):
    """Ints stay ints in the JSON (5, not 5.0)."""
    if isinstance(x, float) and x.is_integer():
        return int(x)
    return round(x, 4) if isinstance(x, float) else x


def nums(v):
    return [num(float(a)) for a in v]


def generate(data, cubes=None, key="all"):
    """Returns (model dict, errors, warnings)."""
    errors, warnings = [], []
    fmt = data.get("meta", {}).get("model_format")
    if fmt != "java_block":
        errors.append('the model format is "%s", not Java Block/Item' % fmt)
    elements = [e for e in data["elements"] if e.get("type", "cube") == "cube"]
    by_name = {}
    for e in elements:
        by_name.setdefault(e.get("name"), []).append(e)
    if cubes:
        chosen = []
        for name in cubes:
            if name not in by_name:
                errors.append('cube "%s" listed in models.json is not in the model' % name)
            elif len(by_name[name]) > 1:
                errors.append('two cubes are named "%s": rename one' % name)
            else:
                chosen.append(by_name[name][0])
    else:
        chosen = [e for e in elements if e.get("export", True) is not False]

    textures_used = set()
    out_elements = []
    for e in chosen:
        name = e.get("name", "cube")
        el = {"from": nums(e["from"]), "to": nums(e["to"])}
        r = [float(a) for a in (e.get("rotation") or [0, 0, 0])]
        axes = [i for i in range(3) if abs(r[i]) > 1e-9]
        if len(axes) > 1:
            errors.append('cube "%s" is rotated on more than one axis (block models allow one)' % name)
        elif axes:
            a = r[axes[0]]
            if abs(a) > 45 + 1e-9:
                errors.append('cube "%s" is rotated %.1f degrees (block models allow -45 to 45)' % (name, a))
            el["rotation"] = {"angle": num(a), "axis": AXES[axes[0]], "origin": nums(e.get("origin", [8, 8, 8]))}
            if e.get("rescale"):
                el["rotation"]["rescale"] = True
        if e.get("shade") is False:
            el["shade"] = False
        if e.get("light_emission"):
            el["light_emission"] = e["light_emission"]
        faces = {}
        for f in FACE_ORDER:
            face = e.get("faces", {}).get(f)
            if not face or face.get("texture") is None:
                continue
            textures_used.add(face["texture"])
            fo = {"uv": nums(face["uv"])}
            if face.get("rotation"):
                fo["rotation"] = face["rotation"]
            fo["texture"] = "#" + key
            if face.get("cullface"):
                fo["cullface"] = face["cullface"]
            if face.get("tint") is not None and face.get("tint", -1) >= 0:
                fo["tintindex"] = face["tint"]
            faces[f] = fo
        if not faces:
            warnings.append('cube "%s": every face is set to none, cube skipped' % name)
            continue
        el["faces"] = faces
        out_elements.append(el)
    if len(textures_used) > 1:
        errors.append("the faces use %d different textures; the block JSON gives every face the one key #%s"
                      % (len(textures_used), key))

    res = data.get("resolution", {"width": 16, "height": 16})
    model = {}
    if data.get("parent"):
        model["parent"] = data["parent"]
    if data.get("ambientocclusion") is False:
        model["ambientocclusion"] = False
    model["texture_size"] = [int(res["width"]), int(res["height"])]
    model["textures"] = {"particle": "#" + key}
    model["elements"] = out_elements
    if data.get("display"):
        model["display"] = data["display"]
    return model, errors, warnings


def render(model, nl="\r\n"):
    """JSON text with tabs, one face per line (like the hand-written templates)."""
    text = json.dumps(model, indent="\t")
    # put each face object and each rotation on one line
    lines, out, i = text.split("\n"), [], 0
    while i < len(lines):
        line = lines[i]
        stripped = line.strip()
        if stripped.endswith("{") and (stripped.startswith('"rotation"') or
                                       any(stripped.startswith('"%s"' % f) for f in FACE_ORDER)):
            depth, j, parts = 0, i, []
            while True:
                parts.append(lines[j].strip())
                depth += lines[j].count("{") + lines[j].count("[") - lines[j].count("}") - lines[j].count("]")
                if depth == 0:
                    break
                j += 1
            joined = " ".join(parts).replace("[ ", "[").replace(" ]", "]").replace("{ ", "{").replace(" }", "}")
            indent = line[:len(line) - len(line.lstrip())]
            out.append(indent + joined)
            i = j + 1
            continue
        if stripped.endswith("[") and stripped.startswith(('"from"', '"to"', '"uv"', '"origin"', '"texture_size"')):
            j, parts = i, []
            while True:
                parts.append(lines[j].strip())
                if lines[j].strip().startswith("]"):
                    break
                j += 1
            indent = line[:len(line) - len(line.lstrip())]
            out.append(indent + " ".join(parts).replace("[ ", "[").replace(" ]", "]"))
            i = j + 1
            continue
        out.append(line)
        i += 1
    return nl.join(out) + nl


def in_sync(model, path):
    try:
        return json.load(open(path, encoding="utf-8")) == json.loads(json.dumps(model))
    except (OSError, ValueError):
        return False


def main(argv):
    args = [a for a in argv[1:] if not a.startswith("--")]
    opts = {a.split("=", 1)[0]: (a.split("=", 1)[1] if "=" in a else True) for a in argv[1:] if a.startswith("--")}
    # also accept "--cubes A,B" / "--key all" as two arguments
    for flag in ("--cubes", "--key"):
        if flag in argv:
            i = argv.index(flag)
            if i + 1 < len(argv):
                opts[flag] = argv[i + 1]
                if argv[i + 1] in args:
                    args.remove(argv[i + 1])
    if len(args) < 2:
        print(__doc__)
        return 2
    bb, out = args[0], args[1]
    cubes = opts["--cubes"].split(",") if isinstance(opts.get("--cubes"), str) else None
    key = opts["--key"] if isinstance(opts.get("--key"), str) else "all"
    data = json.load(open(bb, encoding="utf-8"))
    model, errors, warnings = generate(data, cubes, key)
    for e in errors:
        print("ERROR:", e)
    for w in warnings:
        print("WARNING:", w)
    if errors:
        print("Nothing written: fix the errors in Blockbench first.")
        return 1
    if in_sync(model, out):
        print("No change.")
        return 0
    if "--check" in opts:
        print("Would change", out, "(run without --check to write it).")
        return 1
    open(out, "w", encoding="utf-8", newline="").write(render(model))
    print("Wrote", out)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
