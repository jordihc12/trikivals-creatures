package com.jordi.trikivalscreatures.entity.core.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.model.ModelPart;
import net.minecraft.util.math.Direction;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * What a {@link ModelPart.Cuboid} was built with, saved by {@code ModelCuboidMixin}, so a copy of the cube with
 * fewer faces can be built through the real constructor (see {@link TexturePassModels}).
 * <p>
 * Why: Sodium (and renderers like it) hook the cuboid constructor, keep their own copy of the cube from the
 * constructor's arguments and draw only that copy; they never read {@code cuboid.sides}. A cube must therefore
 * always be created with its real arguments: building one with placeholder arguments and replacing its
 * {@code sides} afterwards draws the placeholder under Sodium (the DracoPez texture bug, 2026-12-18).
 */
@Environment(EnvType.CLIENT)
public interface CuboidSource {
    /** Faces are created in this order, skipping the ones not asked for (see the Cuboid constructor). */
    List<Direction> FACE_ORDER = List.of(Direction.DOWN, Direction.UP, Direction.WEST, Direction.NORTH,
            Direction.EAST, Direction.SOUTH);

    /** The arguments this cube was built with, or null if unknown. */
    @Nullable
    Args trikivals$getArgs();

    /** The constructor arguments of a cube (x, y, z as given, before the dilation is applied). */
    record Args(int u, int v, float x, float y, float z, float sizeX, float sizeY, float sizeZ,
                float extraX, float extraY, float extraZ, boolean mirror,
                float textureWidth, float textureHeight, Set<Direction> faces) {

        /** The face direction of each entry of {@code cuboid.sides}, in order. */
        public List<Direction> sideDirections() {
            return FACE_ORDER.stream().filter(this.faces::contains).toList();
        }

        /** A new cube like this one with only these faces, built through the real constructor. */
        public ModelPart.Cuboid withFaces(Set<Direction> kept) {
            return new ModelPart.Cuboid(this.u, this.v, this.x, this.y, this.z, this.sizeX, this.sizeY, this.sizeZ,
                    this.extraX, this.extraY, this.extraZ, this.mirror, this.textureWidth, this.textureHeight,
                    kept.isEmpty() ? EnumSet.noneOf(Direction.class) : EnumSet.copyOf(kept));
        }
    }

    /** The saved arguments of a cube, or null if they weren't saved (a cube some other code built oddly). */
    @Nullable
    static Args argsOf(ModelPart.Cuboid cuboid) {
        Args args = ((CuboidSource) cuboid).trikivals$getArgs();
        if (args == null || args.faces().size() != cuboid.sides.length) {
            return null;
        }
        return args;
    }
}
