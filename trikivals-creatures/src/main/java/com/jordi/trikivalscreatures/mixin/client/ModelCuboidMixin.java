package com.jordi.trikivalscreatures.mixin.client;

import com.jordi.trikivalscreatures.entity.core.client.CuboidSource;
import net.minecraft.client.model.ModelPart;
import net.minecraft.util.math.Direction;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import java.util.EnumSet;
import java.util.Set;

/**
 * Saves the arguments every model cube was built with (see {@link CuboidSource}).
 * <p>
 * Injects at the end of the constructor, so it doesn't touch the instructions Sodium redirects at its start.
 * At that point the x, y and z arguments have already been moved by the dilation (and swapped when mirrored),
 * so the original values are read from minX / minY / minZ, which the constructor sets from them first.
 */
@Mixin(ModelPart.Cuboid.class)
public class ModelCuboidMixin implements CuboidSource {
    @Shadow @Final public float minX;
    @Shadow @Final public float minY;
    @Shadow @Final public float minZ;

    @Unique
    private CuboidSource.Args trikivals$args;

    @Inject(method = "<init>", at = @At("TAIL"))
    private void trikivals$saveArgs(int u, int v, float x, float y, float z, float sizeX, float sizeY, float sizeZ,
                                    float extraX, float extraY, float extraZ, boolean mirror,
                                    float textureWidth, float textureHeight, Set<Direction> sides, CallbackInfo ci) {
        Set<Direction> faces = sides.isEmpty() ? EnumSet.noneOf(Direction.class) : EnumSet.copyOf(sides);
        this.trikivals$args = new CuboidSource.Args(u, v, this.minX, this.minY, this.minZ, sizeX, sizeY, sizeZ,
                extraX, extraY, extraZ, mirror, textureWidth, textureHeight, faces);
    }

    @Override
    public CuboidSource.Args trikivals$getArgs() {
        return this.trikivals$args;
    }
}
