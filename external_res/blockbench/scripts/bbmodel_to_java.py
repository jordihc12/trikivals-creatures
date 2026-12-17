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
  - a cube with "Mirror UV" on is written with .mirrored(), like Blockbench's own export;
  - a face whose texture is set to none in Blockbench is left out, using
    cuboid(x, y, z, w, h, d, EnumSet.of(...)). Blockbench "up" is Minecraft's DOWN (Java model
    space has Y pointing down) and Blockbench east/west are Minecraft's WEST/EAST (X is flipped).

Usage:
  python bbmodel_to_java.py MODEL.bbmodel MODEL.java            # rewrite the method in MODEL.java
  python bbmodel_to_java.py MODEL.bbmodel MODEL.java --check     # only report, write nothing
Only the body of getTexturedModelData() is replaced; the rest of the Java file is kept as is.
The texture size in TexturedModelData.of(...) comes from the .bbmodel's resolution.
ERROR lines mean the game would not show what Blockbench shows (UVs the box layout can't express,
inflate, cubes outside any group, duplicate part names): nothing is written until they are fixed
in Blockbench. WARNING lines are only reported.
Exit code: 0 = in sync or written, 1 = errors, or changes needed (--check).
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
        self.errors = []
        self.warnings = []
        self.names = {}  # parent variable -> child names, to catch duplicates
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
        label = "c%d (%s)" % (i, e.get("name", "cube"))
        if e.get("inflate"):
            self.errors.append("%s: inflate %.3f can't be exported (the game would draw it without it)"
                               % (label, e["inflate"]))
        faces = e["faces"]
        mirror = bool(e.get("mirror_uv"))
        # Box UV: the strip starts at the east face; mirrored cubes swap east and west.
        side = faces["west" if mirror else "east"]["uv"]
        u = min(side[0], side[2])
        v = min(side[1], side[3]) - size[2]
        self.check_box_uv(label, faces, u, v, size, mirror)
        kept = [d for face, d in FACE_TO_DIR.items()
                if face in faces and faces[face].get("texture") is not None]
        self.faces_total += 6
        self.faces_kept += len(kept)
        if not kept:
            self.warnings.append("%s: every face is set to none, cube skipped" % label)
            return None
        if mirror and len(kept) != 6:
            self.errors.append("%s: a mirrored cube with faces set to none can't be exported; turn off "
                               "Mirror UV or show every face" % label)
        dims = "%s, %s, %s, %s, %s, %s" % (f(ox), f(oy), f(oz), f(size[0]), f(size[1]), f(size[2]))
        if len(kept) == 6:
            call = ".cuboid(%s, new Dilation(0.0F))" % dims
        else:
            dirs = ", ".join("Direction." + d for d in DIR_ORDER if d in kept)
            call = ".cuboid(%s, EnumSet.of(%s))" % (dims, dirs)
        if mirror:
            return ".uv(%s, %s).mirrored()%s.mirrored(false)" % (uvnum(u), uvnum(v), call)
        return ".uv(%s, %s)%s" % (uvnum(u), uvnum(v), call)

    def check_box_uv(self, label, faces, u, v, s, mirror=False):
        dx, dy, dz = s
        expect = {  # Blockbench face -> box-UV rectangle (x0, y0, x1, y1), order-free
            "up": (u + dz, v, u + dz + dx, v + dz),
            "down": (u + dz + dx, v, u + dz + dx + dx, v + dz),
            "east": (u, v + dz, u + dz, v + dz + dy),
            "north": (u + dz, v + dz, u + dz + dx, v + dz + dy),
            "west": (u + dz + dx, v + dz, u + dz + dx + dz, v + dz + dy),
            "south": (u + dz + dx + dz, v + dz, u + 2 * dz + 2 * dx, v + dz + dy),
        }
        if mirror:
            expect["east"], expect["west"] = expect["west"], expect["east"]
        for face, (x0, y0, x1, y1) in expect.items():
            if face not in faces or faces[face].get("texture") is None:
                continue
            uv = faces[face]["uv"]
            got = (min(uv[0], uv[2]), min(uv[1], uv[3]), max(uv[0], uv[2]), max(uv[1], uv[3]))
            want = (min(x0, x1), min(y0, y1), max(x0, x1), max(y0, y1))
            if any(abs(got[k] - want[k]) > TOL for k in range(4)):
                self.errors.append("%s %s: UV %s is not box UV (expected %s); the game would use the box layout"
                                   % (label, face, [round(t, 3) for t in uv], [round(t, 3) for t in want]))

    def emit_group(self, node, parent_var, parent_origin):
        g = self.group(node)
        name = ident(g["name"])
        origin = g["origin"]
        pivot = self.rel(origin, parent_origin)
        rotation = self.rot(g.get("rotation"))
        self.add_name(parent_var, name)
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
                self.add_name(name, "%s_c%d" % (name, i))
                pivot_c = self.rel(e["origin"], origin)
                self.lines.append('%s.addChild("%s_c%d", ModelPartBuilder.create()%s, %s);'
                                  % (name, name, i, c, self.transform(pivot_c, self.rot(e.get("rotation")))))
            else:
                self.emit_group(item, name, origin)

    def add_name(self, parent_var, name):
        seen = self.names.setdefault(parent_var, set())
        if name in seen:
            where = "the root" if parent_var == "modelPartData" else '"%s"' % parent_var
            self.errors.append('two parts named "%s" in %s (the game keeps only one): rename a group' % (name, where))
        seen.add(name)

    def run(self):
        for node in self.data["outliner"]:
            if isinstance(node, str):
                e = self.elements[self.index[node]] if node in self.index else {}
                self.errors.append("cube %s is outside any group (the game can't show it): put it in a group"
                                   % e.get("name", node))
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


METHOD = re.compile(r"(public static TexturedModelData getTexturedModelData\(\) \{\n)(.*?)(\n    \}\n)", re.S)

CLASS_TEMPLATE = """package {package};

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import net.minecraft.client.model.*;
import net.minecraft.client.render.entity.model.EntityModel;
import net.minecraft.client.render.entity.model.EntityModelLayer;
import net.minecraft.client.render.entity.state.EntityRenderState;
import net.minecraft.util.Identifier;

// Created by check_models.py from {bbmodel}.
// getTexturedModelData() is generated from the .bbmodel: change the model in Blockbench, not here.
// TODO: use this creature's render state, register LAYER in TrikiValsCreaturesClient and write the renderer.
public class {cls} extends EntityModel<EntityRenderState> {{
    public static final EntityModelLayer LAYER = new EntityModelLayer(Identifier.of(TrikiValsCreatures.MOD_ID, "{layer}"), "main");

    public {cls}(ModelPart root) {{
        super(root);
    }}

    public static TexturedModelData getTexturedModelData() {{
        return null;
    }}
}}
"""


def new_class(java_path, bbmodel_name):
    """Source of a new model class for java_path (package taken from the path after src/main/java)."""
    norm = java_path.replace("\\", "/")
    cls = norm.rsplit("/", 1)[-1][:-len(".java")]
    package = norm.split("src/main/java/", 1)[1].rsplit("/", 1)[0].replace("/", ".")
    layer = re.sub(r"model$", "", cls.lower()) or cls.lower()
    return CLASS_TEMPLATE.format(package=package, cls=cls, layer=layer, bbmodel=bbmodel_name)


def generate(data, src):
    """Convert a .bbmodel. Returns a dict: new (new Java source, or None if the method isn't found),
    changed, errors, warnings, faces_kept, faces_total, cubes. src may use CRLF; new keeps its line ends."""
    conv = Converter(data)
    lines = conv.run()
    res = data.get("resolution", {"width": 64, "height": 64})
    body = method_body(lines, int(res["width"]), int(res["height"]))
    nl = "\r\n" if "\r\n" in src else "\n"
    src_n = src.replace("\r\n", "\n")
    out = {"errors": conv.errors, "warnings": conv.warnings, "faces_kept": conv.faces_kept,
           "faces_total": conv.faces_total, "cubes": conv.faces_total // 6, "new": None, "changed": False}
    m = METHOD.search(src_n)
    if not m:
        conv.errors.append("getTexturedModelData() not found (it must start with "
                           "'public static TexturedModelData getTexturedModelData() {' and end with '    }')")
        return out
    new = src_n[:m.start(2)] + body + src_n[m.end(2):]
    if "EnumSet.of(" in body:
        for imp in ("import java.util.EnumSet;", "import net.minecraft.util.math.Direction;"):
            if imp not in new:
                last = list(re.finditer(r"^import .*;$", new, re.M))[-1]
                new = new[:last.end()] + "\n" + imp + new[last.end():]
    out["changed"] = new != src_n
    out["new"] = new.replace("\n", nl)
    return out


def main(argv):
    args = [a for a in argv[1:] if not a.startswith("--")]
    if len(args) < 2:
        print(__doc__)
        return 2
    bb, java = args[0], args[1]
    check = "--check" in argv
    data = json.load(open(bb, encoding="utf-8"))
    src = open(java, encoding="utf-8", newline="").read()
    r = generate(data, src)
    print("%s: %d cubes, drawing %d of %d faces" % (bb, r["cubes"], r["faces_kept"], r["faces_total"]))
    for e in r["errors"]:
        print("ERROR:", e)
    for w in r["warnings"]:
        print("WARNING:", w)
    if r["errors"]:
        print("Nothing written: fix the errors in Blockbench first.")
        return 1
    if not r["changed"]:
        print("No change.")
        return 0
    if check:
        print("Would change", java, "(run without --check to write it).")
        return 1
    open(java, "w", encoding="utf-8", newline="").write(r["new"])
    print("Wrote", java)
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv))
