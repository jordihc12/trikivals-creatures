#!/usr/bin/env python3
"""
group_rotations.py - move per-cube rotations of a Blockbench Generic Model into groups.

Java entity models can't rotate a single cube, so every rotated cube becomes its own part when
exported. This script groups, inside each group, the cubes that share exactly the same rotation into
one new child group that carries the rotation, and sets the cubes' own rotation to 0. Cubes with the
same rotation but a different pivot are shifted so they end up exactly where they were.

Usage: python group_rotations.py IN.bbmodel OUT.bbmodel
New groups are named <parent>_r<n>. The geometry is checked (every cube corner, rest pose) before
writing; nothing is written if any corner moves more than 0.0001 px.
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
    elements = {e["uuid"]: e for e in data["elements"]}
    out = {}

    def walk(node, chain):
        g = groups.get(node["uuid"], node)
        chain = chain + [(g["origin"], g.get("rotation", [0, 0, 0]))]
        for c in node["children"]:
            if isinstance(c, str):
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
        if not isinstance(n, str):
            walk(n, [])
    return out


def transform(p, origin, r):
    if not any(abs(a) > 1e-9 for a in r):
        return p
    q = apply(rot_matrix(r), [p[i] - origin[i] for i in range(3)])
    return [q[i] + origin[i] for i in range(3)]


def regroup(data):
    groups = {g["uuid"]: g for g in data["groups"]}
    elements = {e["uuid"]: e for e in data["elements"]}
    names = {g["name"] for g in data["groups"]}
    created = 0

    def walk(node):
        nonlocal created
        g = groups[node["uuid"]]
        buckets = {}
        order = []
        for c in node["children"]:
            if isinstance(c, str):
                e = elements[c]
                r = tuple(e.get("rotation", [0, 0, 0]))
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
            data["groups"].append(ng)
            groups[ng["uuid"]] = ng
            new_children.append({"uuid": ng["uuid"], "isOpen": False, "children": members})
            created += 1
        node["children"] = new_children

    for root in data["outliner"]:
        if not isinstance(root, str):
            walk(root)
    return created


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2
    raw = open(argv[1], encoding="utf-8").read()
    data = json.loads(raw)
    before = world_corners(data)
    out = copy.deepcopy(data)
    created = regroup(out)
    after = world_corners(out)
    worst = max(max(math.dist(p, q) for p, q in zip(before[k], after[k])) for k in before)
    rotated = sum(1 for e in out["elements"] if any(abs(a) > 1e-9 for a in e.get("rotation", [0, 0, 0])))
    print("new groups: %d, cubes still rotated: %d, largest corner change: %.2e px" % (created, rotated, worst))
    if worst > EPS or set(before) != set(after):
        print("Geometry changed, nothing written.")
        return 1
    compact = json.dumps(data, ensure_ascii=False, separators=(",", ":")) == raw
    text = json.dumps(out, ensure_ascii=False, separators=(",", ":") if compact else None)
    open(argv[2], "w", encoding="utf-8", newline="").write(text)
    print("Wrote", argv[2])
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
