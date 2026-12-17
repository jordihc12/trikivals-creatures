package com.jordi.trikivalscreatures.entity.palgaster;

import net.minecraft.entity.LivingEntity;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.random.Random;

/**
 * Client-side choice of the Palgaster mesh animation from what the creature is doing. Shared by every creature
 * drawn with the Palgaster renderer, whatever its base class. Call {@link #tick} every client tick.
 *
 * <p>Animations (names from the .bbmodel, see palgaster.anim):
 * <ul>
 *     <li>On land, by speed (blocks per tick): idle, walk, trot, run, gallop; strafe_back when moving backwards.
 *     Walking gaits play faster or slower with the speed so the feet keep up with the ground.</li>
 *     <li>Idle for a while: random peck, call or graze; after {@link #REST_AFTER} ticks without moving or
 *     a rider, it lies down (rest) until it moves again.</li>
 *     <li>In water: swim when moving, float when still.</li>
 *     <li>Jumps: jump_start when it takes off, jump_air while in the air, jump_land when it lands.</li>
 *     <li>hurt when it takes damage, death when it dies.</li>
 * </ul>
 * Changing animation blends from the old pose for {@link #BLEND_TICKS} ticks.
 */
public final class PalgasterAnimator {
    /** Ticks to blend from the previous animation into the new one. */
    public static final float BLEND_TICKS = 4.0f;
    /** Ticks standing still (no rider) before lying down. */
    private static final int REST_AFTER = 600;

    // Gait limits (blocks per tick, smoothed) and the speed each gait animation was made for
    private static final float IDLE_BELOW = 0.012f;
    private static final float WALK_BELOW = 0.09f;
    private static final float TROT_BELOW = 0.17f;
    private static final float RUN_BELOW = 0.25f;
    private static final float WALK_SPEED = 0.05f;
    private static final float TROT_SPEED = 0.13f;
    private static final float RUN_SPEED = 0.21f;
    private static final float GALLOP_SPEED = 0.31f;

    // Lengths (seconds) of the one-shot animations, so they end where the .bbmodel ends them
    private static final float HURT_LENGTH = 0.36f;
    private static final float PECK_LENGTH = 0.7f;
    private static final float CALL_LENGTH = 1.6f;
    private static final float GRAZE_LENGTH = 6.0f;
    private static final float JUMP_START_LENGTH = 0.36f;
    private static final float JUMP_LAND_LENGTH = 0.5f;
    private static final float DEATH_LENGTH = 1.3f;

    private float speed;
    private int stillTicks;
    private int airTicks;
    private int lastHurtTime;

    // Current animation and its clock (seconds of animation played, already scaled by the playback rate)
    private String animation = "idle";
    private float clock;
    private float rate = 1.0f;

    // One-shot animation playing over the base one ("" = none)
    private String oneShot = "";
    private float oneShotLength;

    // Animation being blended out
    private String previous = "";
    private float previousTime;
    private int switchAge = -1000;

    public void tick(LivingEntity entity) {
        double dx = entity.getX() - entity.lastX;
        double dz = entity.getZ() - entity.lastZ;
        float moved = (float) Math.sqrt(dx * dx + dz * dz);
        this.speed += (moved - this.speed) * 0.35f;
        Random random = entity.getRandom();

        boolean inWater = entity.isTouchingWater() && entity.getFluidHeight(FluidTags.WATER) > 0.6;
        boolean airborne = !entity.isOnGround() && !inWater && !entity.hasVehicle();
        boolean ridden = entity.hasPassengers();

        // ---- events that start a one-shot
        if (entity.deathTime > 0 || entity.isDead()) {
            startOneShot(entity, "death", DEATH_LENGTH, DEATH_LENGTH / 0.95f);
        } else if (entity.hurtTime > 0 && this.lastHurtTime == 0) {
            startOneShot(entity, "hurt", HURT_LENGTH, 1.0f);
        }
        this.lastHurtTime = entity.hurtTime;

        if (airborne) {
            this.airTicks++;
            if (this.airTicks == 1 && entity.getY() - entity.lastY > 0.2 && this.oneShot.isEmpty()) {
                startOneShot(entity, "jump_start", JUMP_START_LENGTH, 1.0f);
            }
        } else {
            if (this.airTicks > 8 && !inWater && this.oneShot.isEmpty()) {
                startOneShot(entity, "jump_land", JUMP_LAND_LENGTH, 1.0f);
            }
            this.airTicks = 0;
        }

        // ---- base animation from what it is doing
        String next;
        float nextRate = 1.0f;
        if (inWater) {
            next = this.speed > 0.03f ? "swim" : "float";
        } else if (this.airTicks > 3) {
            next = "jump_air";
        } else if (this.speed < IDLE_BELOW) {
            next = this.stillTicks > REST_AFTER && !ridden ? "rest" : "idle";
        } else if (movingBackwards(entity, dx, dz)) {
            next = "strafe_back";
        } else if (this.speed < WALK_BELOW) {
            next = "walk";
            nextRate = this.speed / WALK_SPEED;
        } else if (this.speed < TROT_BELOW) {
            next = "trot";
            nextRate = this.speed / TROT_SPEED;
        } else if (this.speed < RUN_BELOW) {
            next = "run";
            nextRate = this.speed / RUN_SPEED;
        } else {
            next = "gallop";
            nextRate = this.speed / GALLOP_SPEED;
        }
        this.rate = MathHelper.clamp(nextRate, 0.6f, 1.5f);

        if (next.equals("idle") || next.equals("rest")) {
            this.stillTicks++;
        } else {
            this.stillTicks = 0;
        }

        // Moving cancels the idle extras
        if (!next.equals("idle") && isIdleExtra(this.oneShot)) {
            stopOneShot(entity);
        }
        // Idle extras: now and then it pecks, calls or grazes
        if (next.equals("idle") && this.oneShot.isEmpty() && this.stillTicks > 40 && random.nextInt(260) == 0) {
            int pick = random.nextInt(10);
            if (pick < 5) {
                startOneShot(entity, "peck", PECK_LENGTH, 1.0f);
            } else if (pick < 7) {
                startOneShot(entity, "call", CALL_LENGTH, 1.0f);
            } else {
                startOneShot(entity, "graze", GRAZE_LENGTH, 1.0f);
            }
        }

        // ---- one-shot over the base animation
        if (!this.oneShot.isEmpty()) {
            if (this.clock >= this.oneShotLength && !this.oneShot.equals("death")) {
                stopOneShot(entity);
            } else {
                this.clock += this.rate / 20.0f;
                return;
            }
        }

        if (!next.equals(this.animation)) {
            switchTo(entity, next);
        }
        this.clock += this.rate / 20.0f;
    }

    private static boolean isIdleExtra(String name) {
        return name.equals("peck") || name.equals("call") || name.equals("graze");
    }

    private boolean movingBackwards(LivingEntity entity, double dx, double dz) {
        float yaw = entity.bodyYaw * MathHelper.RADIANS_PER_DEGREE;
        double forward = -MathHelper.sin(yaw) * dx + MathHelper.cos(yaw) * dz;
        return forward < -0.6 * Math.sqrt(dx * dx + dz * dz);
    }

    private void startOneShot(LivingEntity entity, String name, float length, float playRate) {
        if (this.oneShot.equals(name) || this.oneShot.equals("death")) {
            return;
        }
        this.oneShot = name;
        this.oneShotLength = length;
        switchTo(entity, name);
        this.rate = playRate;
    }

    private void stopOneShot(LivingEntity entity) {
        this.oneShot = "";
        this.rate = 1.0f;
    }

    private void switchTo(LivingEntity entity, String name) {
        this.previous = this.animation;
        this.previousTime = this.clock;
        this.switchAge = entity.age;
        this.animation = name;
        this.clock = 0.0f;
    }

    /** Current animation. */
    public String animation() {
        return this.animation;
    }

    /** Seconds into the current animation. */
    public float animationTime(LivingEntity entity, float tickDelta) {
        float t = this.clock + tickDelta * this.rate / 20.0f;
        return this.oneShot.isEmpty() || this.oneShot.equals("death") ? t : Math.min(t, this.oneShotLength);
    }

    /** Animation being blended out ("" = none). */
    public String previousAnimation() {
        return this.previous;
    }

    /** Where the previous animation was when it was left (seconds). */
    public float previousTime() {
        return this.previousTime;
    }

    /** How far into the new animation the blend is: 0 = old pose, 1 = new pose. */
    public float blend(LivingEntity entity, float tickDelta) {
        return MathHelper.clamp((entity.age - this.switchAge + tickDelta) / BLEND_TICKS, 0.0f, 1.0f);
    }
}
