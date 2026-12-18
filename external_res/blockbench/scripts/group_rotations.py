#!/usr/bin/env python3
"""
group_rotations.py - move per-cube rotations of a Blockbench Generic Model into groups.

Java entity models can't rotate a single cube, so every rotated cube becomes its own part when
exported. This script groups, inside each group, the cubes that share exactly the same rotation into
one new child group that carries the rotation, and sets the cubes' own rotation to 0. Cubes with the
same rotation but a different pivot are shifted so they end up exactly where they were.

Usage:
  python group_rotations.py MODEL.bbmodel              # fix MODEL.bbmodel in place
  python group_rotations.py IN.bbmodel OUT.bbmodel     # write the result to OUT
  python group_rotations.py MODEL.bbmodel --check      # only report, write nothing
New groups are named <parent>_r<n>. The geometry is checked (every cube corner, rest pose) before
writing; nothing is written if any corner moves more than 0.0001 px. A model with no rotated cubes
left is not written at all, so running the script twice changes nothing.
Exit code: 0 = nothing (left) to do, or written; 1 = changes needed (--check) or can't be fixed.
Rotated cubes outside any group (at the root of the outliner) can't be moved: put them in a group.
Block models (Java Block/Item format) are skipped: block JSON only supports rotations on cubes.
"""
import copy
import json
import math
import sys
import uuid

EPS = 1e-4


def rot_matrix(r):
    """Blockbench cube/group rotation (degrees) -> 3x3 matrix, Blockbench space.

    Same composition as Minecraft's ModelPart (rotationZYX: Rz * Ry * Rx); verified below by
    comparing corners before and after."""
    rx, ry, rz = (math.radians(a) for a in r)
    cx, sx, cy, sy, cz, sz = math.cos(rx), math.sin(rx), math.cos(ry), math.sin(ry), math.cos(rz), math.sin(rz)
    Rx = [[1, 0, 0], [0, cx, -sx], [0, sx, cx]]
    Ry = [[cy, 0, sy], [0, 1, 0], [-sy, 0, cy]]
    Rz = [[cz, -sz, 0], [sz, cz, 0], [0, 0, 1]]
    return mul(mul(Rz, Ry), Rx)


def mul(a, b):
    return [[sum(a[i][k] * b[k][j] for k in range(3)) for j in range(3)] for i in range(3)]


def apply(m, v):
    return [sum(m[i][k] * v[k] for k in range(3)) for i in range(3)]


def transpose(m):
    return [[m[j][i] for j in range(3)] for i in range(3)]


def corners(e):
    a, b = e["from"], e["to"]
    return [[(a, b)[i >> k & 1][k] for k in range(3)] for i in range(8)]


def world_corners(data):
    """Rest-pose position of every cube corner, following group and cube rotations (Blockbench space)."""
    groups = {g["uuid"]: g for g in data.get("groups", [])}
    elements = {e["uuid"]: e for e in data["elements"] if is_cube(e)}
    out = {}

    def walk(node, chain):
        g = groups.get(node["uuid"], node)
        chain = chain + [(g["origin"], g.get("rotation", [0, 0, 0]))]
        for c in node["children"]:
            if isinstance(c, str):
                if c not in elements:
                    continue
                e = elements[c]
                pts = []
                for p in corners(e):
                    p = transform(p, e["origin"], e.get("rotation", [0, 0, 0]))
                    for origin, r in reversed(chain):
                        p = transform(p, origin, r)
                    pts.append(p)
                out[c] = pts
            else:
                walk(c, chain)

    for n in data["outliner"]:
        if isinstance(n, str):
            if n in elements:
                e = elements[n]
                out[n] = [transform(p, e["origin"], e.get("rotation", [0, 0, 0])) for p in corners(e)]
        else:
            walk(n, [])
    return out


def transform(p, origin, r):
    if not any(abs(a) > 1e-9 for a in r):
        return p
    q = apply(rot_matrix(r), [p[i] - origin[i] for i in range(3)])
    return [q[i] + origin[i] for i in range(3)]


def is_cube(e):
    return e.get("type", "cube") == "cube" and "from" in e and "to" in e


def is_rotated(e):
    return any(abs(a) > 1e-9 for a in (e.get("rotation") or [0, 0, 0]))


def root_rotated(data):
    """Names of rotated cubes placed at the root of the outliner (outside any group)."""
    elements = {e["uuid"]: e for e in data["elements"] if is_cube(e)}
    return [elements[n].get("name", "?") for n in data["outliner"]
            if isinstance(n, str) and n in elements and is_rotated(elements[n])]


def is_block_model(data):
    return data.get("meta", {}).get("model_format") in ("java_block", "optifine_entity_block")


def regroup(data):
    groups = {g["uuid"]: g for g in data.get("groups", [])}
    elements = {e["uuid"]: e for e in data["elements"] if is_cube(e)}
    names = {g["name"] for g in data["groups"]}
    created = 0

    def walk(node):
        nonlocal created
        g = groups.get(node["uuid"], node)
        buckets = {}
        order = []
        for c in node["children"]:
            if isinstance(c, str) and c in elements:
                e = elements[c]
                r = tuple(e.get("rotation") or [0, 0, 0])
                if any(abs(a) > 1e-9 for a in r):
                    if r not in buckets:
                        buckets[r] = []
                        order.append(("bucket", r))
                    buckets[r].append(c)
                    continue
            order.append(("keep", c))
        new_children = []
        n = 0
        for kind, item in order:
            if kind == "keep":
                if not isinstance(item, str):
                    walk(item)
                new_children.append(item)
                continue
            r = item
            members = buckets[r]
            pivot = list(elements[members[0]]["origin"])
            R = rot_matrix(r)
            Rinv = transpose(R)
            for c in members:
                e = elements[c]
                q = e["origin"]
                # Same rotation about pivot p instead of q: shift the cube by d = (I - R^-1)(p - q)
                pq = [pivot[i] - q[i] for i in range(3)]
                back = apply(Rinv, pq)
                d = [pq[i] - back[i] for i in range(3)]
                e["from"] = [e["from"][i] + d[i] for i in range(3)]
                e["to"] = [e["to"][i] + d[i] for i in range(3)]
                e["origin"] = list(pivot)
                e["rotation"] = [0, 0, 0]
            n += 1
            name = "%s_r%d" % (g["name"], n)
            while name in names:
                n += 1
                name = "%s_r%d" % (g["name"], n)
            names.add(name)
            ng = copy.deepcopy(g)
            ng.update({"name": name, "uuid": str(uuid.uuid4()), "origin": pivot, "rotation": list(r),
                       "children": [], "isOpen": False, "selected": False, "primary_selected": False})
            data.setdefault("groups", []).append(ng)
            groups[ng["uuid"]] = ng
            new_children.append({"uuid": ng["uuid"], "isOpen": False, "children": members})
            created += 1
        node["children"] = new_children

    for root in data["outliner"]:
        if not isinstance(root, str):
            walk(root)
    return created


def analyze(data):
    """Return (regrouped copy, new groups, names of rotated root cubes, largest corner change in px)."""
    before = world_corners(data)
    out = copy.deepcopy(data)
    created = regroup(out)
    after = world_corners(out)
    if set(before) != set(after):
        return out, created, root_rotated(out), float("inf")
    worst = 0.0
    for k in before:
        worst = max([worst] + [math.dist(p, q) for p, q in zip(before[k], after[k])])
    return out, created, root_rotated(out), worst


def dump(original_raw, data):
    """Serialize like the original file: compact if it was compact."""
    compact = json.dumps(json.loads(original_raw), ensure_ascii=False, separators=(",", ":")) == original_raw
    return json.dumps(data, ensure_ascii=False, separators=(",", ":") if compact else None)


def main(argv):
    args = [a for a in argv[1:] if not a.startswith("--")]
    check = "--check" in argv
    if not args:
        print(__doc__)
        return 2
    src = args[0]
    dst = args[1] if len(args) > 1 else src
    raw = open(src, encoding="utf-8").read()
    data = json.loads(raw)
    if is_block_model(data):
        print("%s is a block model: rotations stay on the cubes, nothing to do." % src)
        return 0
    out, created, root, worst = analyze(data)
    rotated = sum(1 for e in out["elements"] if is_cube(e) and is_rotated(e))
    print("new groups: %d, cubes still rotated: %d, largest corner change: %.2e px" % (created, rotated, worst))
    status = 0
    if root:
        print("ERROR: rotated cubes outside any group (put them in a group first): %s" % ", ".join(root))
        status = 1
    if worst > EPS:
        print("Geometry changed, nothing written.")
        return 1
    if created == 0:
        print("Nothing to do." if not root else "Nothing written.")
        return status
    if check:
        print("Would add %d group(s) (run without --check to write)." % created)
        return 1
    open(dst, "w", encoding="utf-8", newline="").write(dump(raw, out))
    print("Wrote", dst)
    return status


if __name__ == "__main__":
    sys.exit(main(sys.argv))
