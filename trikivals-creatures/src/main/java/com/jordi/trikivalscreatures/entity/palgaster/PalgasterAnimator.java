package com.jordi.trikivalscreatures.entity.palgaster;

import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.tag.FluidTags;

/**
 * Client-side choice of the Palgaster mesh animation (idle / walk / run / swim) from how fast the creature
 * moves. Shared by every creature drawn with the Palgaster renderer, whatever its base class.
 * Call {@link #tick} every client tick.
 */
public final class PalgasterAnimator {
    private float speed;
    private String animation = "idle";
    private int animationStart;

    public void tick(LivingEntity entity) {
        double dx = entity.getX() - entity.lastX;
        double dz = entity.getZ() - entity.lastZ;
        float moved = (float) Math.sqrt(dx * dx + dz * dz);
        this.speed += (moved - this.speed) * 0.35f;

        String next;
        if (entity.isTouchingWater() && entity.getFluidHeight(FluidTags.WATER) > 0.6) {
            next = "swim";
        } else if (this.speed > 0.17f) {
            next = "run";
        } else if (this.speed > 0.015f) {
            next = "walk";
        } else {
            next = "idle";
        }
        if (!next.equals(this.animation)) {
            this.animation = next;
            this.animationStart = entity.age;
        }
    }

    public String animation() {
        return this.animation;
    }

    /** Seconds since the current animation started. */
    public float animationTime(LivingEntity entity, float tickDelta) {
        return (entity.age - this.animationStart + tickDelta) / 20.0f;
    }
}
