package com.jordi.trikivalscreatures.entity.core.anim;

import net.minecraft.entity.Entity;

import java.util.function.Predicate;

/**
 * Common movement checks for {@link AnimationRules}. They work on the client for every entity.
 */
public final class Motion {
    /** Squared movement per tick below which an entity counts as still (0.02 blocks/tick). */
    public static final double STILL_SQUARED = 0.0004;

    private Motion() {}

    /** Squared distance moved since last tick (3D). */
    public static double squaredSpeed(Entity entity) {
        double dx = entity.getX() - entity.lastX;
        double dy = entity.getY() - entity.lastY;
        double dz = entity.getZ() - entity.lastZ;
        return dx * dx + dy * dy + dz * dz;
    }

    /** Moved at all since last tick (3D). */
    public static Predicate<Entity> moving() {
        return entity -> squaredSpeed(entity) > STILL_SQUARED;
    }

    /** Moved more than {@code blocksPerTick} since last tick (3D). */
    public static Predicate<Entity> fasterThan(double blocksPerTick) {
        double squared = blocksPerTick * blocksPerTick;
        return entity -> squaredSpeed(entity) > squared;
    }

    /** Horizontal movement (vanilla movement vector) above the threshold. */
    public static Predicate<Entity> movingHorizontally(double threshold) {
        return entity -> entity.getMovement().horizontalLength() > threshold;
    }

    /** In the air and going down faster than {@code speed}. */
    public static Predicate<Entity> falling(double speed) {
        return entity -> !entity.isOnGround() && entity.getMovement().getY() < -speed;
    }

    public static Predicate<Entity> inWater() {
        return Entity::isTouchingWater;
    }
}
