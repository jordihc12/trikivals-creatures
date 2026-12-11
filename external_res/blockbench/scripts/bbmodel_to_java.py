#!/usr/bin/env python3
"""
bbmodel_to_java.py - write the getTexturedModelData() of a Fabric (Yarn) entity model from a
Blockbench "Generic Model" (.bbmodel), without converting the project to Modded Entity.

Why: Blockbench's Modded Entity conversion breaks the UVs of 0-thick planes, and it does not
leave out faces. This script keeps the layout the mod already uses:
  - every group (bone) becomes a ModelPartData named like the group, in lower case;
  - a cube with no rotation goes into its group's own builder;
  - a cube with a rotation becomes a child part "<group>_c<n>" (n = the cube's index in the
    .bbmodel) carrying the rotation, because Java cuboids can't rotate by themselves;
  - UVs are box UV: one uv(u, v) per cube, taken from the cube's east face. The script checks
    every face against the box layout and warns where a face's UV can't be expressed that way;
  - a face whose texture is set to none in Blockbench is left out, using
    cuboid(x, y, z, w, h, d, EnumSet.of(...)). Blockbench "up" is Minecraft's DOWN (Java model
    space has Y pointing down) and Blockbench east/west are Minecraft's WEST/EAST (X is flipped).

Usage:
  python bbmodel_to_java.py MODEL.bbmodel MODEL.java            # rewrite the method in MODEL.java
  python bbmodel_to_java.py MODEL.bbmodel MODEL.java --check     # only report, write nothing
Only the body of getTexturedModelData() is replaced; the rest of the Java file is kept as is.
The texture size in TexturedModelData.of(...) comes from the .bbmodel's resolution.
"""
import json
import re
import sys

TOL = 0.01
# Blockbench face -> Minecraft Direction (Java model space: X and Y flipped)
FACE_TO_DIR = {"up": "DOWN", "down": "UP", "east": "WEST", "west": "EAST",
               "north": "NORTH", "south": "SOUTH"}
DIR_ORDER = ["DOWN", "UP", "WEST", "NORTH", "EAST", "SOUTH"]


def f(x):
    s = "%.4f" % x
    if s == "-0.0000":
        s = "0.0000"
    return s + "F"


def uvnum(x):
    r = round(x)
    return str(int(r)) if abs(x - r) < 1e-6 else ("%.4f" % x).rstrip("0").rstrip(".") + "F"


def ident(name):
    s = re.sub(r"[^a-z0-9_]", "_", name.lower())
    return ("_" + s) if s[0].isdigit() else s


class Converter:
    def __init__(self, data):
        self.data = data
        self.elements = data["elements"]
        self.index = {e["uuid"]: i for i, e in enumerate(self.elements)}
        self.groups = {g["uuid"]: g for g in data.get("groups", [])}
        self.lines = []
        self.warnings = []
        self.faces_total = 0
        self.faces_kept = 0

    def group(self, node):
        g = self.groups.get(node["uuid"], node)  # bbmodel 4.x keeps group data inline
        return g

    @staticmethod
    def rel(child_origin, parent_origin):
        dx, dy, dz = (child_origin[i] - parent_origin[i] for i in range(3))
        return -dx, -dy, dz

    @staticmethod
    def rot(r):
        import math
        rx, ry, rz = (r or [0, 0, 0])
        return -math.radians(rx), -math.radians(ry), math.radians(rz)

    def transform(self, pivot, rotation):
        x, y, z = pivot
        if any(abs(a) > 1e-9 for a in rotation):
            p, yw, rl = rotation
            return "ModelTransform.of(%s, %s, %s, %s, %s, %s)" % (f(x), f(y), f(z), f(p), f(yw), f(rl))
        return "ModelTransform.origin(%s, %s, %s)" % (f(x), f(y), f(z))

    def cuboid(self, e, origin):
        i = self.index[e["uuid"]]
        a, b = e["from"], e["to"]
        lo = [min(a[k], b[k]) for k in range(3)]
        hi = [max(a[k], b[k]) for k in range(3)]
        size = [hi[k] - lo[k] for k in range(3)]
        # Java offset: x and y flipped around the origin
        ox = -(hi[0] - origin[0])
        oy = origin[1] - hi[1]
        oz = lo[2] - origin[2]
        if e.get("inflate"):
            self.warnings.append("c%d: inflate %.3f ignored" % (i, e["inflate"]))
        faces = e["faces"]
        east = faces["east"]["uv"]
        u = min(east[0], east[2])
        v = min(east[1], east[3]) - size[2]
        self.check_box_uv(i, faces, u, v, size)
        kept = [d for face, d in FACE_TO_DIR.items()
                if face in faces and faces[face].get("texture") is not None]
        self.faces_total += 6
        self.faces_kept += len(kept)
        if not kept:
            self.warnings.append("c%d: every face is set to none, cube skipped" % i)
            return None
        dims = "%s, %s, %s, %s, %s, %s" % (f(ox), f(oy), f(oz), f(size[0]), f(size[1]), f(size[2]))
        if len(kept) == 6:
            call = ".cuboid(%s, new Dilation(0.0F))" % dims
        else:
            dirs = ", ".join("Direction." + d for d in DIR_ORDER if d in kept)
            call = ".cuboid(%s, EnumSet.of(%s))" % (dims, dirs)
        return ".uv(%s, %s)%s" % (uvnum(u), uvnum(v), call)

    def check_box_uv(self, i, faces, u, v, s):
        dx, dy, dz = s
        expect = {  # Blockbench face -> box-UV rectangle (x0, y0, x1, y1), order-free
            "up": (u + dz, v, u + dz + dx, v + dz),
            "down": (u + dz + dx, v, u + dz + dx + dx, v + dz),
            "east": (u, v + dz, u + dz, v + dz + dy),
            "north": (u + dz, v + dz, u + dz + dx, v + dz + dy),
            "west": (u + dz + dx, v + dz, u + dz + dx + dz, v + dz + dy),
            "south": (u + dz + dx + dz, v + dz, u + 2 * dz + 2 * dx, v + dz + dy),
        }
        for face, (x0, y0, x1, y1) in expect.items():
            if face not in faces or faces[face].get("texture") is None:
                continue
            uv = faces[face]["uv"]
            got = (min(uv[0], uv[2]), min(uv[1], uv[3]), max(uv[0], uv[2]), max(uv[1], uv[3]))
            want = (min(x0, x1), min(y0, y1), max(x0, x1), max(y0, y1))
            if any(abs(got[k] - want[k]) > TOL for k in range(4)):
                self.warnings.append("c%d %s: UV %s is not box UV (expected %s); the game will use the box layout"
                                     % (i, face, [round(t, 3) for t in uv], [round(t, 3) for t in want]))

    def emit_group(self, node, parent_var, parent_origin):
        g = self.group(node)
        name = ident(g["name"])
        origin = g["origin"]
        pivot = self.rel(origin, parent_origin)
        rotation = self.rot(g.get("rotation"))
        builder = "ModelPartBuilder.create()"
        order = []  # rotated cubes and subgroups, in outliner order
        for child in node.get("children", []):
            if isinstance(child, str):
                e = self.elements[self.index[child]]
                if e.get("type", "cube") != "cube" or e.get("export") is False:
                    continue
                if any(abs(a) > 1e-9 for a in (e.get("rotation") or [0, 0, 0])):
                    order.append(e)
                else:
                    c = self.cuboid(e, origin)
                    if c:
                        builder += c
            else:
                order.append(child)
        self.lines.append('ModelPartData %s = %s.addChild("%s", %s, %s);'
                          % (name, parent_var, name, builder, self.transform(pivot, rotation)))
        for item in order:
            if "uuid" in item and item["uuid"] in self.index and "from" in item:
                e = item
                c = self.cuboid(e, e["origin"])
                if not c:
                    continue
                i = self.index[e["uuid"]]
                pivot_c = self.rel(e["origin"], origin)
                self.lines.append('%s.addChild("%s_c%d", ModelPartBuilder.create()%s, %s);'
                                  % (name, name, i, c, self.transform(pivot_c, self.rot(e.get("rotation")))))
            else:
                self.emit_group(item, name, origin)

    def run(self):
        for node in self.data["outliner"]:
            if isinstance(node, str):
                self.warnings.append("cube at the root (outside any group) skipped")
                continue
            self.emit_group(node, "modelPartData", [0.0, 24.0, 0.0])
        return self.lines


def method_body(lines, width, height):
    out = ["        ModelData modelData = new ModelData();",
           "        ModelPartData modelPartData = modelData.getRoot();",
           ""]
    out += ["        " + l for l in lines]
    out += ["", "        return TexturedModelData.of(modelData, %d, %d);" % (width, height)]
    return "\n".join(out)


def main(argv):
    if len(argv) < 3:
        print(__doc__)
        return 2
    bb, java = argv[1], argv[2]
    check = "--check" in argv
    data = json.load(open(bb, encoding="utf-8"))
    conv = Converter(data)
    lines = conv.run()
    res = data.get("resolution", {"width": 64, "height": 64})
    body = method_body(lines, int(res["width"]), int(res["height"]))

    src = open(java, encoding="utf-8", newline="").read()
    nl = "\r\n" if "\r\n" in src else "\n"
    src_n = src.replace("\r\n", "\n")
    m = re.search(r"(public static TexturedModelData getTexturedModelData\(\) \{\n)(.*?)(\n    \}\n)", src_n, re.S)
    if not m:
        print("getTexturedModelData() not found in", java)
        return 1
    new = src_n[:m.start(2)] + body + src_n[m.end(2):]
    if "EnumSet.of(" in body:
        for imp in ("import java.util.EnumSet;", "import net.minecraft.util.math.Direction;"):
            if imp not in new:
                last = list(re.finditer(r"^import .*;$", new, re.M))[-1]
                new = new[:last.end()] + "\n" + imp + new[last.end():]

    print("%s: %d cubes, drawing %d of %d faces" % (bb, len([l for l in lines if ".cuboid(" in l]) +
                                                    sum(l.count(".cuboid(") - 1 for l in lines if ".cuboid(" in l),
                                                    conv.faces_kept, conv.faces_total))
    for w in conv.warnings:
        print("WARNING:", w)
    if new == src_n:
        print("No change.")
    elif check:
        print("Would change", java, "(run without --check to write it).")
    else:
        open(java, "w", encoding="utf-8", newline="").write(new.replace("\n", nl))
        print("Wrote", java)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
