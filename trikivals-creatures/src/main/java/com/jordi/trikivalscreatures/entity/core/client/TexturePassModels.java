package com.jordi.trikivalscreatures.entity.core.client;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.model.ModelPart;
import net.minecraft.client.model.ModelTransform;
import net.minecraft.client.texture.NativeImage;
import net.minecraft.resource.ResourceManager;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.Direction;

import java.io.IOException;
import java.io.InputStream;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Pattern;

import org.joml.Matrix3f;
import org.joml.Vector3f;

/**
 * Copies of a baked box model that keep only the faces one texture actually paints.
 * <p>
 * A box model sends every face of every cuboid each frame, and a model drawn once per texture layer
 * (base, tinted overlay, emissive...) sends all of them once per layer, even where that layer's texture
 * is fully transparent. A transparent face costs the same CPU time as a visible one (its vertices are
 * built every frame and, for translucent layers like eyes/emissive, sorted every frame), so a layer that
 * paints a few pixels but draws the whole model wastes almost all of its work. This is what made the
 * DracoPez cost ~37 vanilla fish (benchmark 2026-12-04).
 * <p>
 * {@link #paintedBy} reads the texture once (renderers are rebuilt on every resource reload, so texture
 * edits are picked up) and returns a copy of the model tree in which:
 * <ul>
 *     <li>every part is kept, with its name, pivot, rotation, scale and visibility, so animations made for
 *     the model ({@code createAnimation(root)}) and {@code getChild} calls work unchanged;</li>
 *     <li>a face is kept only if at least one texel under it has alpha above 0 in that texture;</li>
 *     <li>faces with no area (the edges of a 0-thick plane) are dropped: they can never be seen;</li>
 *     <li><b>fixed rotations are baked</b>: a part named {@code <anything>_r<n>} or {@code <anything>_c<n>}
 *     (the groups made by {@code group_rotations.py} and the rotated-cube wrappers written by
 *     {@code bbmodel_to_java.py}) that has no child parts, no scale and is visible has its pivot and rotation
 *     applied to its cubes' corners once, here. Those cubes move into the parent part and the part is left
 *     empty, so it keeps its name (lookups by name still work) but is skipped when drawing. Since faces got
 *     cheap, positioning parts (one matrix rotation per part per layer per frame) was the main cost:
 *     DracoPez ~129 -> ~50 parts per fish (estimate, to be benchmarked). <b>Never animate a {@code _r<n>} /
 *     {@code _c<n>} part</b>: once baked, moving it has no effect. Animate the bone above it;</li>
 *     <li>a part with nothing left to draw in this layer (no faces in it or below it) is made invisible, so
 *     the renderer doesn't position it either. Animations don't change visibility, so this only skips work;
 *     code that sets {@code visible = true} on such a part only brings back that (empty) cost.</li>
 * </ul>
 * Use one copy per layer, each built from the layer's own texture:
 * <pre>{@code
 * ModelPart root = context.getPart(MyModel.LAYER);
 * new MyModel(TexturePassModels.paintedBy(root, BASE_TEXTURE, context.getResourceManager(), "my_creature/base"));
 * new MyModel(TexturePassModels.paintedBy(root, GLOW_TEXTURE, context.getResourceManager(), "my_creature/glow"));
 * }</pre>
 * If the texture can't be read, the full model is returned and a warning logged, so nothing disappears.
 * For a layer whose texture changes per entity (variants), filter with each variant texture and keep one
 * model per variant, or don't filter that layer.
 * Not for models whose cuboids are picked at random by other features (stuck arrows on players): a part
 * may end up with no cuboids.
 * <p>
 * <b>Renderers that replace cube drawing (Sodium, and Iris through it)</b> keep their own copy of every cube,
 * made from the cube constructor's arguments, and never read {@code cuboid.sides}. So:
 * <ul>
 *     <li>a cube that loses faces is rebuilt through the real constructor from its saved arguments
 *     ({@link CuboidSource}), with only the kept faces turned on. Every renderer draws that correctly. A cube
 *     whose arguments weren't saved is kept whole;</li>
 *     <li>fixed rotations are baked only when none of those renderers is installed ({@link #REPLACING_RENDERERS}):
 *     a baked (rotated) cube can't be described by the constructor's arguments, so with Sodium the
 *     {@code _r<n>} / {@code _c<n>} parts stay normal rotated parts.</li>
 * </ul>
 * Never build a cube with placeholder arguments and swap its {@code sides} afterwards, except on the bake path
 * (vanilla renderer only): Sodium would draw the placeholder (DracoPez texture bug, 2026-12-18).
 */
@Environment(EnvType.CLIENT)
public final class TexturePassModels {
    private TexturePassModels() {}

    /** Parts whose fixed rotation is baked into their cubes (see the class comment). */
    private static final Pattern BAKED_PART = Pattern.compile(".*_[rc]\\d+");

    /** Mods that draw model cubes from their own copy (see the class comment). Add more here if found. */
    public static final List<String> REPLACING_RENDERERS = List.of("sodium");

    /** True when no installed mod replaces cube drawing, so fixed rotations can be baked. */
    private static final boolean BAKE = REPLACING_RENDERERS.stream().noneMatch(FabricLoader.getInstance()::isModLoaded);

    /** Why baking is off, for the log line ("" when it's on). */
    private static final String NO_BAKE_REASON = REPLACING_RENDERERS.stream()
            .filter(FabricLoader.getInstance()::isModLoaded).findFirst()
            .map(id -> ", baking off: " + id + " draws cubes itself").orElse("");

    /**
     * @param root    the baked model (e.g. {@code context.getPart(layer)}); not modified
     * @param texture full texture id, e.g. {@code mymod:textures/entity/x/x_glow.png}
     * @param label   name used in the log line that reports how many faces are kept
     */
    public static ModelPart paintedBy(ModelPart root, Identifier texture, ResourceManager resources, String label) {
        try (InputStream in = resources.open(texture); NativeImage image = NativeImage.read(in)) {
            int[] faces = new int[4]; // [kept, total, parts baked, cubes kept whole (arguments unknown)]
            ModelPart copy = copy(root, image, faces);
            TrikiValsCreatures.LOGGER.info("{}: drawing {} of {} faces in {} parts, {} fixed rotations baked{} ({} paints only those faces)",
                    label, faces[0], faces[1], drawnParts(copy), faces[2], NO_BAKE_REASON, texture);
            if (faces[3] > 0) {
                TrikiValsCreatures.LOGGER.warn("{}: {} cubes drawn whole: their constructor arguments weren't saved",
                        label, faces[3]);
            }
            return copy;
        } catch (IOException | RuntimeException e) {
            TrikiValsCreatures.LOGGER.warn("{}: could not read {}, drawing the whole model", label, texture, e);
            return root;
        }
    }

    private static ModelPart copy(ModelPart part, NativeImage image, int[] faces) {
        List<ModelPart.Cuboid> cuboids = new ArrayList<>();
        for (ModelPart.Cuboid cuboid : part.cuboids) {
            faces[1] += cuboid.sides.length;
            CuboidSource.Args args = CuboidSource.argsOf(cuboid);
            if (args == null) {
                // Unknown arguments: a copy couldn't be built safely, so the cube is drawn whole
                faces[0] += cuboid.sides.length;
                faces[3]++;
                cuboids.add(cuboid);
                continue;
            }
            List<Direction> directions = args.sideDirections();
            Set<Direction> kept = EnumSet.noneOf(Direction.class);
            for (int i = 0; i < cuboid.sides.length; i++) {
                ModelPart.Quad quad = cuboid.sides[i];
                if (hasArea(quad) && isPainted(quad, image)) {
                    kept.add(directions.get(i));
                }
            }
            faces[0] += kept.size();
            if (kept.size() == cuboid.sides.length) {
                cuboids.add(cuboid);
            } else if (!kept.isEmpty()) {
                cuboids.add(args.withFaces(kept));
            }
        }

        Map<String, ModelPart> children = new LinkedHashMap<>();
        part.children.forEach((name, child) -> {
            ModelPart childCopy = copy(child, image, faces);
            if (BAKE && BAKED_PART.matcher(name).matches() && canBake(childCopy)) {
                bakeInto(childCopy, cuboids);
                childCopy = emptyLike(childCopy);
                faces[2]++;
            }
            children.put(name, childCopy);
        });

        ModelPart copy = new ModelPart(cuboids, children);
        copy.setDefaultTransform(part.getDefaultTransform());
        copy.setTransform(part.getTransform()); // origin and rotation (getTransform has no scale)
        copy.xScale = part.xScale;
        copy.yScale = part.yScale;
        copy.zScale = part.zScale;
        copy.visible = part.visible && hasFaces(copy);
        copy.hidden = part.hidden;
        return copy;
    }

    /** True if the part or any part below it still has a face to draw in this layer. */
    private static boolean hasFaces(ModelPart part) {
        if (!part.cuboids.isEmpty()) {
            return true;
        }
        for (ModelPart child : part.children.values()) {
            if (child.visible) {
                return true;
            }
        }
        return false;
    }

    /** A part with no child parts, no scale and visible: its cubes can be moved into its parent. */
    private static boolean canBake(ModelPart part) {
        return part.children.isEmpty() && part.visible && !part.hidden
                && part.xScale == 1.0F && part.yScale == 1.0F && part.zScale == 1.0F;
    }

    /**
     * Adds the part's cubes to {@code target} (its parent's cuboid list) as they look from the parent:
     * the part's pivot and rotation (its rest pose, as {@link ModelPart#applyTransform} would apply them)
     * are applied to every corner and face normal once. UVs are unchanged.
     */
    private static void bakeInto(ModelPart part, List<ModelPart.Cuboid> target) {
        ModelTransform t = part.getDefaultTransform();
        // Same rotation as applyTransform: Quaternionf().rotationZYX(roll, yaw, pitch)
        Matrix3f rotation = new Matrix3f().rotationZYX(t.roll(), t.yaw(), t.pitch());
        for (ModelPart.Cuboid cuboid : part.cuboids) {
            List<ModelPart.Quad> quads = new ArrayList<>(cuboid.sides.length);
            float[] min = {Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE};
            float[] max = {-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE};
            for (ModelPart.Quad quad : cuboid.sides) {
                ModelPart.Vertex[] vertices = new ModelPart.Vertex[quad.vertices().length];
                for (int i = 0; i < vertices.length; i++) {
                    ModelPart.Vertex v = quad.vertices()[i];
                    // Vertex positions and the pivot are both in model pixels (applyTransform divides both by 16)
                    Vector3f p = rotation.transform(new Vector3f(v.x(), v.y(), v.z())).add(t.x(), t.y(), t.z());
                    vertices[i] = new ModelPart.Vertex(p.x(), p.y(), p.z(), v.u(), v.v());
                    min[0] = Math.min(min[0], p.x()); max[0] = Math.max(max[0], p.x());
                    min[1] = Math.min(min[1], p.y()); max[1] = Math.max(max[1], p.y());
                    min[2] = Math.min(min[2], p.z()); max[2] = Math.max(max[2], p.z());
                }
                Vector3f normal = rotation.transform(new Vector3f(quad.direction()));
                quads.add(new ModelPart.Quad(vertices, normal));
            }
            if (!quads.isEmpty()) {
                target.add(cuboidOf(quads, min, max));
            }
        }
    }

    /** An empty stand-in with the same name, pose and visibility: never drawn, still found by name. */
    private static ModelPart emptyLike(ModelPart part) {
        ModelPart empty = new ModelPart(new ArrayList<>(), new LinkedHashMap<>());
        empty.setDefaultTransform(part.getDefaultTransform());
        empty.setTransform(part.getTransform());
        empty.visible = part.visible;
        empty.hidden = part.hidden;
        return empty;
    }

    /** Parts that get a transform when the model is drawn (vanilla skips parts with no cubes and no children). */
    private static int drawnParts(ModelPart part) {
        if (!part.visible || (part.cuboids.isEmpty() && part.children.isEmpty())) {
            return 0;
        }
        int parts = 1;
        for (ModelPart child : part.children.values()) {
            parts += drawnParts(child);
        }
        return parts;
    }

    /**
     * A cuboid holding exactly these baked faces (at most 6). The constructor builds placeholder faces (one per
     * direction asked for), which are then replaced by the given ones (their own vertices and UVs).
     * <b>Bake path only</b> (no Sodium-like renderer, see {@link #BAKE}): those renderers draw the placeholders.
     */
    private static ModelPart.Cuboid cuboidOf(List<ModelPart.Quad> quads, float[] min, float[] max) {
        Set<Direction> placeholders = EnumSet.noneOf(Direction.class);
        for (int i = 0; i < quads.size(); i++) {
            placeholders.add(Direction.values()[i]);
        }
        ModelPart.Cuboid cuboid = new ModelPart.Cuboid(0, 0,
                min[0], min[1], min[2], max[0] - min[0], max[1] - min[1], max[2] - min[2],
                0.0F, 0.0F, 0.0F, false, 1.0F, 1.0F, placeholders);
        for (int i = 0; i < quads.size(); i++) {
            cuboid.sides[i] = quads.get(i);
        }
        return cuboid;
    }

    /** False for faces with (almost) no area, such as the 4 edges of a 0-thick plane. */
    private static boolean hasArea(ModelPart.Quad quad) {
        ModelPart.Vertex[] v = quad.vertices();
        float ax = v[1].x() - v[0].x(), ay = v[1].y() - v[0].y(), az = v[1].z() - v[0].z();
        float bx = v[3].x() - v[0].x(), by = v[3].y() - v[0].y(), bz = v[3].z() - v[0].z();
        float cx = ay * bz - az * by, cy = az * bx - ax * bz, cz = ax * by - ay * bx;
        return cx * cx + cy * cy + cz * cz > 1.0E-8F; // squared area of the face, in model pixels
    }

    /** True if any texel of the face's UV rectangle has alpha above 0 (at least one texel is checked). */
    private static boolean isPainted(ModelPart.Quad quad, NativeImage image) {
        float minU = Float.MAX_VALUE, maxU = -Float.MAX_VALUE, minV = Float.MAX_VALUE, maxV = -Float.MAX_VALUE;
        for (ModelPart.Vertex vertex : quad.vertices()) {
            minU = Math.min(minU, vertex.u());
            maxU = Math.max(maxU, vertex.u());
            minV = Math.min(minV, vertex.v());
            maxV = Math.max(maxV, vertex.v());
        }
        int width = image.getWidth();
        int height = image.getHeight();
        int x0 = clamp((int) Math.floor(minU * width + 1.0E-3F), 0, width - 1);
        int x1 = clamp((int) Math.ceil(maxU * width - 1.0E-3F), x0 + 1, width);
        int y0 = clamp((int) Math.floor(minV * height + 1.0E-3F), 0, height - 1);
        int y1 = clamp((int) Math.ceil(maxV * height - 1.0E-3F), y0 + 1, height);
        for (int y = y0; y < y1; y++) {
            for (int x = x0; x < x1; x++) {
                if ((image.getColorArgb(x, y) >>> 24) != 0) {
                    return true;
                }
            }
        }
        return false;
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
