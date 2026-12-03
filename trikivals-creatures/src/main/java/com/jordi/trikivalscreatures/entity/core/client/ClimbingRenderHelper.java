package com.jordi.trikivalscreatures.entity.core.client;

import net.fabricmc.api.EnvType;
import net.fabricmc.api.Environment;
import net.minecraft.client.util.math.MatrixStack;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import org.jetbrains.annotations.Nullable;
import org.joml.Quaternionf;

/**
 * Optional helper for creatures with a ClimberTrait that should lie flat on the wall while climbing
 * (back away from the wall, head up). Creatures that only play a climbing animation don't need it.
 * <p>
 * Usage: copy the trait's {@code getTiltWall()} and {@code getClimbProgress(tickDelta)} into the render state,
 * then call {@link #tiltToWall} in the renderer before drawing the model (in world space, before the body
 * yaw rotation). The model looks right when the creature faces the wall, which is what climbing does.
 */
@Environment(EnvType.CLIENT)
public final class ClimbingRenderHelper {
    private ClimbingRenderHelper() {}

    /**
     * @param wall     direction from the creature towards the wall, or null when not climbing
     * @param progress 0 = upright, 1 = fully on the wall (smoothed by the trait)
     * @param pivotY   height (blocks) to rotate around, usually half the creature's height
     */
    public static void tiltToWall(MatrixStack matrices, @Nullable Direction wall, float progress, float pivotY) {
        if (wall == null || progress <= 0.0F) return;

        // Rotate "up" towards the normal of the wall (pointing away from it): axis = up x normal
        float normalX = -wall.getOffsetX();
        float normalZ = -wall.getOffsetZ();
        matrices.translate(0.0F, pivotY, 0.0F);
        matrices.multiply(new Quaternionf().rotateAxis(progress * MathHelper.HALF_PI, normalZ, 0.0F, -normalX));
        matrices.translate(0.0F, -pivotY, 0.0F);
    }
}
