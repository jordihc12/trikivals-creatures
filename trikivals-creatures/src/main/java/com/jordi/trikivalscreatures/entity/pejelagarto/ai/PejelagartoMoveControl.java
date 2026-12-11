package com.jordi.trikivalscreatures.entity.pejelagarto.ai;

import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoEntity;
import net.minecraft.entity.ai.control.MoveControl;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.util.math.MathHelper;

public class PejelagartoMoveControl extends MoveControl {
    private final PejelagartoEntity pejelagarto;

    public PejelagartoMoveControl(PejelagartoEntity pejelagarto) {
        super(pejelagarto);
        this.pejelagarto = pejelagarto;
    }

    // Speed limits. The swim boost below multiplies the speed every tick, so it must be capped:
    // without the cap it grew forever while idle in water (1.05^400 after 20 s), which threw the
    // Pejelagarto far away and made every move check huge areas (server lag).
    private static final float MIN_SWIM_SPEED = 0.08F;
    private static final float MIN_LAND_SPEED = 0.06F;
    private static final float MAX_SPEED_FACTOR = 2.0F; // = fastest goal speed (escape danger, baby swim)

    private void updateVelocity() {
        float max = Math.max(MIN_SWIM_SPEED,
                (float) this.pejelagarto.getAttributeValue(EntityAttributes.MOVEMENT_SPEED) * MAX_SPEED_FACTOR);
        float speed = this.pejelagarto.getMovementSpeed();
        if (!Float.isFinite(speed)) {
            speed = 0.0F;
        }

        if (this.pejelagarto.isTouchingWater()) {
            this.pejelagarto.setVelocity(this.pejelagarto.getVelocity().add(0.0, 0.005, 0.0));
            speed = Math.max(speed * 1.05F, MIN_SWIM_SPEED);
        } else if (this.pejelagarto.isOnGround()) {
            speed = Math.max(speed, MIN_LAND_SPEED);
        }
        this.pejelagarto.setMovementSpeed(Math.min(speed, max));
    }

    @Override
    public void tick() {
        this.updateVelocity();
        if (this.state == State.MOVE_TO && !this.pejelagarto.getNavigation().isIdle()) {
            double d = this.targetX - this.pejelagarto.getX();
            double e = this.targetY - this.pejelagarto.getY();
            double f = this.targetZ - this.pejelagarto.getZ();
            double g = Math.sqrt(d * d + e * e + f * f);
            if (g < 1.0E-5F) {
                this.entity.setMovementSpeed(0.0F);
            } else {
                e /= g;
                float h = (float)(MathHelper.atan2(f, d) * 180.0F / (float)Math.PI) - 90.0F;
                this.pejelagarto.setYaw(this.wrapDegrees(this.pejelagarto.getYaw(), h, 90.0F));
                this.pejelagarto.bodyYaw = this.pejelagarto.getYaw();
                float i = (float)(this.speed * this.pejelagarto.getAttributeValue(EntityAttributes.MOVEMENT_SPEED));
                this.pejelagarto.setMovementSpeed(MathHelper.lerp(0.125F, this.pejelagarto.getMovementSpeed(), i));
                this.pejelagarto.setVelocity(this.pejelagarto.getVelocity().add(0.0, this.pejelagarto.getMovementSpeed() * e * 0.1, 0.0));
            }
        } else {
            super.tick();
        }
    }
}
