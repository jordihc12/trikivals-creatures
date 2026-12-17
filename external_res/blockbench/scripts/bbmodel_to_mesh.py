#!/usr/bin/env python3
"""
bbmodel_to_mesh.py - export a Blockbench model (cubes, groups, animations) to the binary mesh +
animation files read by the mod's mesh renderers (PalgasterMesh): <name>.mesh and <name>.anim.

Why: the mesh renderer draws every face of the model exactly as Blockbench shows it (per-face UVs,
rotated cubes, any group hierarchy) without turning each rotated cube into its own ModelPart, and
the animations are sampled from Blockbench's own keyframe interpolation (linear, Catmull-Rom, step),
so what you see in Blockbench is what you get in game.

Rules of the model:
  - groups are bones (pivot = group origin). Group rest rotations must be 0 (rotate the cubes).
  - cubes go in their group; a cube's rotation is baked into the mesh.
  - groups whose name starts with "saddle" (and everything inside them) are the saddle: drawn only
    when the creature is saddled, with the saddle texture. Every other cube uses the coat texture.
    Both textures share the same UV layout (the model's resolution).
  - faces with texture "none" and zero-area faces are left out.
  - animation names lose the "animation.<model>." prefix: animation.criatura.walk -> walk.

Usage:
  python bbmodel_to_mesh.py MODEL.bbmodel OUT_DIR NAME [--textures TEX_DIR --coat-prefix P --saddle NAME]
Writes OUT_DIR/NAME.mesh and OUT_DIR/NAME.anim. With --textures, also writes each embedded texture
whose name starts with --coat-prefix (e.g. criatura_skin_) as TEX_DIR/NAME_<rest>.png, and the
texture named --saddle (e.g. criatura_montura.png) as TEX_DIR/NAME_saddle.png.

File formats (big endian; str = unsigned short length + UTF-8):
  .mesh  'PALG', int version = 2, int boneCount, bones {str name, str parent ("" = root),
         float px, py, pz}, int partCount, parts {str name, str bone, byte saddle, int quadCount,
         quadCount * 4 vertices {float x, y, z (Blockbench px), u, v (0..1, top-left), nx, ny, nz}}
  .anim  'PANM', int animCount, anims {str name, float length, bool loop, int samples,
         int boneCount, per bone {str name, samples * (rx, ry, rz, px, py, pz)}}
         Rotations in degrees, already in the renderer's convention (R = Rz * Ry * Rx in Blockbench
         space, like Blockbench's ZYX euler order). Blockbench 5 project files (format_version 5.x)
         keep keyframes in that space and are copied as they are; older files keep them like Bedrock
         (x and y rotation and x position flipped), so those are flipped back here.
         Samples at 20 per second: sample i is at time length * i / (samples - 1).
"""
import base64
import json
import math
import os
import struct
import sys

FPS = 20


# ---------------------------------------------------------------- geometry
def rot_matrix(r):
    """Blockbench cube rotation (degrees) -> 3x3, R = Rz * Ry * Rx (same as group_rotations.py)."""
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


# corners of each face as (x, y, z) picks of (from=0 / to=1), in the order top-left, top-right,
# bottom-right, bottom-left as the face's UV rectangle is drawn in Blockbench
FACES = {
    "north": ([(1, 1, 0), (0, 1, 0), (0, 0, 0), (1, 0, 0)], (0, 0, -1)),
    "south": ([(0, 1, 1), (1, 1, 1), (1, 0, 1), (0, 0, 1)], (0, 0, 1)),
    "east": ([(1, 1, 1), (1, 1, 0), (1, 0, 0), (1, 0, 1)], (1, 0, 0)),
    "west": ([(0, 1, 0), (0, 1, 1), (0, 0, 1), (0, 0, 0)], (-1, 0, 0)),
    "up": ([(0, 1, 0), (1, 1, 0), (1, 1, 1), (0, 1, 1)], (0, 1, 0)),
    "down": ([(0, 0, 1), (1, 0, 1), (1, 0, 0), (0, 0, 0)], (0, -1, 0)),
}


def cube_quads(e, tex_w, tex_h):
    lo = [min(e["from"][k], e["to"][k]) - e.get("inflate", 0) for k in range(3)]
    hi = [max(e["from"][k], e["to"][k]) + e.get("inflate", 0) for k in range(3)]
    rot = e.get("rotation") or [0, 0, 0]
    origin = e.get("origin") or [0, 0, 0]
    m = rot_matrix(rot)
    quads = []
    for face, (corners, normal) in FACES.items():
        fd = e["faces"].get(face)
        if fd is None or fd.get("texture") is None:
            continue
        pts = [[(hi[k] if cc[k] else lo[k]) for k in range(3)] for cc in corners]
        # zero-area face (a plane seen edge-on)
        a = [pts[1][k] - pts[0][k] for k in range(3)]
        b = [pts[3][k] - pts[0][k] for k in range(3)]
        if math.hypot(a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]) < 1e-6:
            continue
        u0, v0, u1, v1 = fd["uv"]
        uvs = [(u0, v0), (u1, v0), (u1, v1), (u0, v1)]
        r = fd.get("rotation", 0) or 0
        for _ in range(int(r) // 90):  # face UV rotation: shift the corners' UVs
            uvs = [uvs[-1]] + uvs[:-1]
        n = apply(m, normal)
        verts = []
        for p, (u, v) in zip(pts, uvs):
            q = apply(m, [p[k] - origin[k] for k in range(3)])
            verts.append([q[k] + origin[k] for k in range(3)] + [u / tex_w, v / tex_h] + n)
        quads.append(verts)
    return quads


# ---------------------------------------------------------------- animation
def catmull(t, p0, p1, p2, p3):
    v0 = (p2 - p0) * 0.5
    v1 = (p3 - p1) * 0.5
    t2, t3 = t * t, t * t * t
    return (2 * p1 - 2 * p2 + v0 + v1) * t3 + (-3 * p1 + 3 * p2 - 2 * v0 - v1) * t2 + v0 * t + p1


def num(v):
    if isinstance(v, (int, float)):
        return float(v)
    v = str(v).strip()
    if not v:
        return 0.0
    try:
        return float(v)
    except ValueError:
        raise SystemExit("Molang expressions are not supported in keyframes: %r" % v)


def channel_value(kfs, t, axis):
    """Blockbench BoneAnimator.interpolate for one axis."""
    if not kfs:
        return 0.0
    before = after = None
    for k in kfs:
        if k["time"] < t:
            if before is None or k["time"] > before["time"]:
                before = k
        else:
            if after is None or k["time"] < after["time"]:
                after = k
    eps = 1e-5

    def val(k, last):
        dp = k["data_points"][-1 if last else 0]
        return num(dp.get(axis, 0))

    if before is not None and abs(before["time"] - t) < eps:
        return val(before, True)
    if after is not None and abs(after["time"] - t) < eps:
        return val(after, False)
    if before is not None and before.get("interpolation") == "step":
        return val(before, True)
    if before is not None and after is None:
        return val(before, True)
    if after is not None and before is None:
        return val(after, False)
    alpha = (t - before["time"]) / (after["time"] - before["time"])
    bi, ai = before.get("interpolation", "linear"), after.get("interpolation", "linear")
    if bi == "linear" and ai == "linear" or bi == "bezier" or ai == "bezier":
        a, b = val(before, True), val(after, False)
        return a + (b - a) * alpha
    # Catmull-Rom through the neighbours, like THREE.SplineCurve in Blockbench
    s = sorted(kfs, key=lambda k: k["time"])
    i = s.index(before)
    pts = []
    if i > 0:
        pts.append(val(s[i - 1], True))
    pts.append(val(before, True))
    pts.append(val(after, False))
    if i + 2 < len(s):
        pts.append(val(s[i + 2], False))
    tt = (alpha + (1 if i > 0 else 0)) / (len(pts) - 1)
    p = (len(pts) - 1) * tt
    ip = int(math.floor(p))
    w = p - ip
    if ip >= len(pts) - 1:
        ip, w = len(pts) - 2, 1.0
    p0 = pts[ip - 1 if ip > 0 else ip]
    p1 = pts[ip]
    p2 = pts[min(ip + 1, len(pts) - 1)]
    p3 = pts[min(ip + 2, len(pts) - 1)]
    return catmull(w, p0, p1, p2, p3)


# ---------------------------------------------------------------- export
def wstr(out, s):
    b = s.encode("utf-8")
    out.write(struct.pack(">H", len(b)))
    out.write(b)


def main(argv):
    if len(argv) < 4:
        raise SystemExit(__doc__)
    src, out_dir, name = argv[1], argv[2], argv[3]
    opts = dict(zip(argv[4::2], argv[5::2]))
    data = json.load(open(src, encoding="utf-8"))
    tex_w = data["resolution"]["width"]
    tex_h = data["resolution"]["height"]
    groups = {g["uuid"]: g for g in data.get("groups", [])}
    elements = {e["uuid"]: e for e in data["elements"]}

    bones = []   # (name, parent, origin)
    parts = []   # (name, bone, saddle, quads)

    def walk(nodes, parent, saddle):
        for node in nodes:
            if isinstance(node, str):
                continue
            g = groups.get(node["uuid"], node)
            if any(abs(a) > 1e-6 for a in (g.get("rotation") or [0, 0, 0])):
                raise SystemExit("group %s has a rest rotation: rotate its cubes instead" % g["name"])
            gname = g["name"]
            is_saddle = saddle or gname.lower().startswith("saddle")
            bones.append((gname, parent, g["origin"]))
            quads = []
            for child in node.get("children", []):
                if isinstance(child, str) and child in elements:
                    e = elements[child]
                    if e.get("type", "cube") != "cube" or e.get("export") is False or e.get("visibility") is False:
                        continue
                    quads += cube_quads(e, tex_w, tex_h)
            if quads:
                parts.append((gname, gname, is_saddle, quads))
            walk(node.get("children", []), gname, is_saddle)

    walk(data["outliner"], "", False)
    os.makedirs(out_dir, exist_ok=True)
    with open(os.path.join(out_dir, name + ".mesh"), "wb") as out:
        out.write(b"PALG")
        out.write(struct.pack(">i", 2))
        out.write(struct.pack(">i", len(bones)))
        for bname, parent, o in bones:
            wstr(out, bname)
            wstr(out, parent)
            out.write(struct.pack(">3f", *o))
        out.write(struct.pack(">i", len(parts)))
        for pname, bone, saddle, quads in parts:
            wstr(out, pname)
            wstr(out, bone)
            out.write(struct.pack(">b", 1 if saddle else 0))
            out.write(struct.pack(">i", len(quads)))
            for q in quads:
                for v in q:
                    out.write(struct.pack(">8f", *v))

    bone_names = {b[0] for b in bones}
    fmt = str(data.get("meta", {}).get("format_version", "4.0"))
    flip = -1.0 if int(fmt.split(".")[0]) < 5 else 1.0
    anims = data.get("animations", [])
    with open(os.path.join(out_dir, name + ".anim"), "wb") as out:
        out.write(b"PANM")
        out.write(struct.pack(">i", len(anims)))
        for a in anims:
            aname = a["name"].split(".")[-1]
            length = float(a.get("length") or 0) or 1.0
            loop = a.get("loop") == "loop"
            samples = max(2, int(round(length * FPS)) + 1)
            tracks = []
            for an in a.get("animators", {}).values():
                if an.get("name") not in bone_names:
                    continue
                kfs = {"rotation": [], "position": []}
                for k in an.get("keyframes", []):
                    if k["channel"] in kfs:
                        kfs[k["channel"]].append(k)
                if not kfs["rotation"] and not kfs["position"]:
                    continue
                vals = []
                for i in range(samples):
                    t = length * i / (samples - 1)
                    rx, ry, rz = (channel_value(kfs["rotation"], t, ax) for ax in "xyz")
                    px, py, pz = (channel_value(kfs["position"], t, ax) for ax in "xyz")
                    vals += [flip * rx, flip * ry, rz, flip * px, py, pz]
                tracks.append((an["name"], vals))
            wstr(out, aname)
            out.write(struct.pack(">f", length))
            out.write(struct.pack(">?", loop))
            out.write(struct.pack(">i", samples))
            out.write(struct.pack(">i", len(tracks)))
            for bname, vals in tracks:
                wstr(out, bname)
                out.write(struct.pack(">%df" % len(vals), *vals))
            print("anim %-14s %5.2fs %-4s %d bones" % (aname, length, "loop" if loop else "once", len(tracks)))

    faces = sum(len(p[3]) for p in parts)
    saddle_faces = sum(len(p[3]) for p in parts if p[2])
    print("%d bones, %d parts, %d faces (%d saddle)" % (len(bones), len(parts), faces, saddle_faces))

    tex_dir = opts.get("--textures")
    if tex_dir:
        prefix = opts.get("--coat-prefix", "")
        saddle_name = opts.get("--saddle")
        os.makedirs(tex_dir, exist_ok=True)
        for t in data.get("textures", []):
            tname = t["name"]
            dest = None
            if saddle_name and tname == saddle_name:
                dest = name + "_saddle.png"
            elif prefix and tname.startswith(prefix):
                dest = name + "_" + tname[len(prefix):]
            if dest:
                raw = base64.b64decode(t["source"].split(",", 1)[1])
                open(os.path.join(tex_dir, dest), "wb").write(raw)
                print("texture %s -> %s" % (tname, dest))


if __name__ == "__main__":
    main(sys.argv)
