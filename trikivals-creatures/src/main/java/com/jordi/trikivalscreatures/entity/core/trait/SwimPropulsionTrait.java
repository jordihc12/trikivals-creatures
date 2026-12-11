package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.Vec3d;

/**
 * Fish-like swimming: while in water it pushes forward (in the direction it faces) proportionally
 * to its movement speed, with water drag. With the default values the top speed is
 * ~0.1 x speed blocks/tick (2 x speed blocks/s). Pair it with a MoveControl that sets the
 * movement speed and pitch.
 */
public final class SwimPropulsionTrait<E extends MobEntity> implements CreatureTrait<E> {
    private final float thrust;
    private final double drag;

    private SwimPropulsionTrait(float thrust, double drag) {
        this.thrust = thrust;
        this.drag = drag;
    }

    public static <E extends MobEntity> TraitSpec<E> spec() {
        return spec(0.01F, 0.9);
    }

    public static <E extends MobEntity> TraitSpec<E> spec(float thrust, double drag) {
        SwimPropulsionTrait<E> shared = new SwimPropulsionTrait<>(thrust, drag); // stateless: one for all
        return entity -> shared;
    }

    @Override
    public boolean travel(E entity, Vec3d movementInput) {
        if (!entity.isLogicalSideForUpdatingMovement() || !entity.isTouchingWater()) {
            return false;
        }
        float speed = entity.getMovementSpeed();
        if (speed > 1.0E-3F) {
            entity.updateVelocity(speed * this.thrust, new Vec3d(0.0, 0.0, 1.0));
        }
        entity.move(MovementType.SELF, entity.getVelocity());
        entity.setVelocity(entity.getVelocity().multiply(this.drag));
        return true;
    }
}
