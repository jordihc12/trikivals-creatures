package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.effect.ModEffects;
import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.RiderKey;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import com.jordi.trikivalscreatures.network.RiderKeyPayload;
import net.minecraft.entity.JumpingMount;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import org.jetbrains.annotations.Nullable;

import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Flying mount (controls like vanilla's Happy Ghast). Every flying mount also walks on the ground.
 * <ul>
 *     <li><b>Space</b> (read from the rider's input, no jump bar):
 *     <ul>
 *         <li>On the ground: creatures that can jump (horse-like) jump as usual; the rest take off.</li>
 *         <li>In the air (e.g. after a jump): takes off.</li>
 *         <li>Flying: stops flying and drops.</li>
 *         <li>Climbing (ClimberTrait): takes off, pushing away from the wall a little.</li>
 *     </ul></li>
 *     <li><b>Flying</b>: W flies towards where the rider looks (look down + W to descend), S the opposite
 *     way at half speed, A / D sideways. No gravity. {@code flightSpeed} is the top speed,
 *     {@code momentum} how much speed it keeps each tick (0 = stops as soon as keys are released,
 *     0.9 = drifts and slows down gradually).</li>
 *     <li>Touching the ground while flying lands it ({@code landOnGround}, default on). No fall damage
 *     while flying. Entering water stops flying.</li>
 *     <li>The rider gets the Flying effect (an indicator only).</li>
 *     <li>Not ridden while flying (rider got off in the air): glides gently down and lands.
 *     Wild flying behaviour (always in the air, taking off and landing on its own) belongs to the
 *     behaviours and is not done yet.</li>
 *     <li>The climb key (ClimberTrait) while flying grabs the wall and stops flying.</li>
 * </ul>
 * Ridden, the rider's client decides when it starts / stops flying (it moves the mount) and tells the server
 * ({@code RiderKey.FLY_START / FLY_STOP}); not ridden, the server decides.
 * The synced key (BOOLEAN, "is flying", for animations) is declared by the entity class.
 */
public final class FlyingTrait<E extends MobEntity> implements CreatureTrait<E> {
    private static final String FLYING_KEY = "Flying";
    private static final double TAKE_OFF_LIFT = 0.35;   // upwards push when taking off from the ground
    private static final int LANDING_GRACE_TICKS = 10;  // right after taking off, touching the ground doesn't land it
    private static final double UNRIDDEN_DESCENT = 0.08; // blocks/tick when nobody controls it
    private static final double BACKWARD_FACTOR = 0.5;   // S flies at half speed, like the Happy Ghast
    private static final int EFFECT_TICKS = 60;
    private static final int ADOPT_WINDOW = 40;          // client ticks after loading in which it takes the saved flight over

    private final Config<E> config;
    private boolean flying;
    private int flightTicks;
    private boolean jumpWasHeld;
    private @Nullable PlayerEntity effectHolder;
    // Client: right after loading, the rider's client takes the flight over from the server (saved state)
    private int adoptTicks = ADOPT_WINDOW;

    private FlyingTrait(Config<E> config) {
        this.config = config;
    }

    //region BUILDER
    /** @param key synced key declared by the entity class (BOOLEAN) */
    public static <E extends MobEntity> Builder<E> builder(TrackedData<Boolean> key) {
        return new Builder<>(key);
    }

    private record Config<E extends MobEntity>(TrackedData<Boolean> key, double flightSpeed, double momentum,
                                               boolean landOnGround, double wallPushOff, Predicate<E> when,
                                               @Nullable Supplier<RegistryEntry<StatusEffect>> riderEffect) {}

    public static final class Builder<E extends MobEntity> {
        private final TrackedData<Boolean> key;
        private double flightSpeed = 0.6;
        private double momentum = 0.6;
        private boolean landOnGround = true;
        private double wallPushOff = 0.5;
        private Predicate<E> when = entity -> true;
        private @Nullable Supplier<RegistryEntry<StatusEffect>> riderEffect = () -> ModEffects.FLYING;

        private Builder(TrackedData<Boolean> key) {
            this.key = key;
        }

        /** Top flying speed in blocks per tick (0.6 = 12 blocks/s, about a galloping horse). */
        public Builder<E> flightSpeed(double blocksPerTick) {
            this.flightSpeed = blocksPerTick;
            return this;
        }

        /**
         * Speed kept from one tick to the next, 0 to 1. 0 = precise hover (stops as soon as keys are released);
         * 0.9 = lots of momentum (keeps drifting, turns wide). Default 0.6.
         */
        public Builder<E> momentum(double momentum) {
            this.momentum = MathHelper.clamp(momentum, 0.0, 0.98);
            return this;
        }

        /** True (default): touching the ground while flying lands it. False: only Space lands it. */
        public Builder<E> landOnGround(boolean land) {
            this.landOnGround = land;
            return this;
        }

        /** Taking off from a wall (climbing) pushes it this far away from the wall. Default 0.5 blocks. */
        public Builder<E> wallPushOff(double blocks) {
            this.wallPushOff = blocks;
            return this;
        }

        /** Extra rule for taking off, e.g. {@code creature -> !creature.isBaby()}. */
        public Builder<E> when(Predicate<E> rule) {
            this.when = rule;
            return this;
        }

        /** Effect shown to the rider while flying (default: Flying). Null for none. */
        public Builder<E> riderEffect(@Nullable Supplier<RegistryEntry<StatusEffect>> effect) {
            this.riderEffect = effect;
            return this;
        }

        public TraitSpec<E> spec() {
            Config<E> config = new Config<>(this.key, this.flightSpeed, this.momentum, this.landOnGround,
                    this.wallPushOff, this.when, this.riderEffect);
            return new TraitSpec<>() {
                @Override
                public CreatureTrait<E> create(E entity) {
                    return new FlyingTrait<>(config);
                }

                @Override
                public void initDataTracker(DataTracker.Builder builder) {
                    builder.add(config.key, false);
                }
            };
        }
    }
    //endregion

    //region STATE
    /** True while flying. Works on both sides (synced). */
    public boolean isFlying(E entity) {
        if (this.simulates(entity)) {
            return this.flying;
        }
        return entity.getDataTracker().get(this.config.key);
    }

    /** Starts flying (also usable by goals). Returns false if it can't right now. */
    public boolean takeOff(E entity) {
        if (this.flying || entity.isTouchingWater() || !this.config.when.test(entity)) {
            return false;
        }
        ClimberTrait<E> climber = this.climber(entity);
        if (climber != null && climber.isInClimbMode()) {
            Direction wall = climber.getWallDirection(entity);
            climber.exitClimbMode();
            if (wall != null) {
                // Away from the wall, so it doesn't stay stuck to it
                entity.move(MovementType.SELF, new Vec3d(-wall.getOffsetX() * this.config.wallPushOff, 0.0,
                        -wall.getOffsetZ() * this.config.wallPushOff));
            }
        }
        this.flying = true;
        this.flightTicks = 0;
        Vec3d velocity = entity.getVelocity();
        entity.setVelocity(velocity.x, entity.isOnGround() ? TAKE_OFF_LIFT : Math.max(velocity.y, 0.0), velocity.z);
        entity.onLanding();
        this.syncFlag(entity);
        return true;
    }

    /** Stops flying: it drops from where it is (also used when grabbing a wall). */
    public void stopFlying(E entity) {
        if (!this.flying) return;
        this.flying = false;
        this.flightTicks = 0;
        Vec3d velocity = entity.getVelocity();
        entity.setVelocity(velocity.x, Math.min(velocity.y, 0.0), velocity.z);
        this.syncFlag(entity);
    }

    private void syncFlag(E entity) {
        if (!entity.getEntityWorld().isClient()) {
            entity.getDataTracker().set(this.config.key, this.flying);
        }
    }

    // The side that moves the entity: the server, or the client of the player riding it
    private boolean simulates(E entity) {
        return !entity.getEntityWorld().isClient() || entity.isLogicalSideForUpdatingMovement();
    }

    @SuppressWarnings("unchecked")
    private @Nullable ClimberTrait<E> climber(E entity) {
        return CreatureHost.traitOf(entity, ClimberTrait.class);
    }

    private static @Nullable PlayerEntity riderOf(MobEntity entity) {
        return entity.getControllingPassenger() instanceof PlayerEntity player ? player : null;
    }

    // Rider's client: changes the flight and tells the server
    private void clientTakeOff(E entity) {
        this.adoptTicks = 0; // the rider decided: don't take the saved state over any more
        if (this.takeOff(entity)) {
            RiderKeyPayload.sendFromClient(RiderKey.FLY_START);
        }
    }

    private void clientStopFlying(E entity) {
        this.adoptTicks = 0;
        if (this.flying) {
            this.stopFlying(entity);
            RiderKeyPayload.sendFromClient(RiderKey.FLY_STOP);
        }
    }
    //endregion

    //region HOOKS
    @Override
    public void tick(E entity) {
        boolean client = entity.getEntityWorld().isClient();
        if (client && this.adoptTicks > 0) {
            this.adoptSavedFlight(entity);
        }
        if (!this.simulates(entity)) return;

        PlayerEntity rider = riderOf(entity);
        // Ridden: only the rider's client decides (the server follows its FLY_START / FLY_STOP)
        boolean decides = client || rider == null;

        if (client && rider != null) {
            boolean jumpHeld = rider.isJumping(); // the rider's own Space key
            if (jumpHeld && !this.jumpWasHeld) {
                this.onSpace(entity);
            }
            this.jumpWasHeld = jumpHeld;
        }

        if (this.flying) {
            this.flightTicks++;
            entity.onLanding(); // no fall damage from flying
            boolean landed = this.config.landOnGround && this.flightTicks > LANDING_GRACE_TICKS && entity.isOnGround();
            // Landing is also checked by the server when ridden (same rule as the rider's client), so the
            // two sides can't stay out of step with the server "flying" on the ground
            if ((decides && (entity.isSubmergedInWater() || entity.hasVehicle())) || landed) {
                if (client) {
                    this.clientStopFlying(entity);
                } else {
                    this.stopFlying(entity);
                }
            }
        }
        if (!client) {
            this.syncFlag(entity);
            this.updateRiderEffect(entity, rider);
        }
    }

    // Rider's client, Space pressed
    private void onSpace(E entity) {
        if (this.flying) {
            this.clientStopFlying(entity);
            return;
        }
        ClimberTrait<E> climber = this.climber(entity);
        boolean climbing = climber != null && climber.isInClimbMode();
        if (entity.isOnGround() && !climbing && entity instanceof JumpingMount mount && mount.canJump()) {
            return; // on the ground it jumps like a horse; Space again in the air takes off
        }
        this.clientTakeOff(entity);
    }

    // Server: what the rider's client decided
    @Override
    public boolean onRiderKey(E entity, PlayerEntity rider, RiderKey key) {
        if (entity.getEntityWorld().isClient() || riderOf(entity) != rider) {
            return false;
        }
        if (key == RiderKey.FLY_START) {
            this.takeOff(entity);
            return true;
        }
        if (key == RiderKey.FLY_STOP) {
            this.stopFlying(entity);
            return true;
        }
        return false;
    }

    // Horse-like mounts: no jump bar while flying (Space lands instead)
    @Override
    public boolean allowsMountJump(E entity) {
        return !this.flying;
    }

    @Override
    public boolean travel(E entity, Vec3d movementInput) {
        if (!this.flying) return false;

        PlayerEntity rider = riderOf(entity);
        Vec3d target = rider != null ? this.riderTarget(rider) : new Vec3d(0.0, -UNRIDDEN_DESCENT, 0.0);
        Vec3d velocity = entity.getVelocity().multiply(this.config.momentum).add(target.multiply(1.0 - this.config.momentum));
        entity.move(MovementType.SELF, velocity);
        entity.setVelocity(velocity);
        entity.onLanding();
        return true;
    }

    // Happy Ghast style: W towards where the rider looks, S the opposite (slower), A / D sideways
    private Vec3d riderTarget(PlayerEntity rider) {
        float forward = rider.forwardSpeed;
        float sideways = rider.sidewaysSpeed;
        double horizontal = 0.0;
        double vertical = 0.0;
        if (forward != 0.0F) {
            float pitch = rider.getPitch() * MathHelper.RADIANS_PER_DEGREE;
            horizontal = MathHelper.cos(pitch);
            vertical = -MathHelper.sin(pitch);
            if (forward < 0.0F) {
                horizontal *= -BACKWARD_FACTOR;
                vertical *= -BACKWARD_FACTOR;
            }
        }
        float yaw = rider.getYaw() * MathHelper.RADIANS_PER_DEGREE;
        double sin = MathHelper.sin(yaw);
        double cos = MathHelper.cos(yaw);
        // forward = (-sin, cos), left = (cos, sin)
        double x = -sin * horizontal + cos * sideways;
        double z = cos * horizontal + sin * sideways;
        Vec3d direction = new Vec3d(x, vertical, z);
        double length = direction.length();
        if (length < 1.0E-4) {
            return Vec3d.ZERO; // no keys: hover (momentum slows it down)
        }
        return direction.multiply(this.config.flightSpeed / Math.max(length, 1.0));
    }

    @Override
    public void write(E entity, WriteView view) {
        view.putBoolean(FLYING_KEY, this.flying);
    }

    @Override
    public void read(E entity, ReadView view) {
        this.flying = view.getBoolean(FLYING_KEY, false);
        this.flightTicks = LANDING_GRACE_TICKS + 1; // loaded in the air: lands normally when it reaches the ground
    }

    /**
     * Client, first ticks only: a ridden mount moves from its rider's client, which starts with no flight
     * after loading. If the server says it is flying, take the flight over from it (same idea as ClimberTrait).
     */
    private void adoptSavedFlight(E entity) {
        this.adoptTicks--;
        if (this.flying || !entity.isLogicalSideForUpdatingMovement() || riderOf(entity) == null) return;
        if (entity.getDataTracker().get(this.config.key)) {
            this.flying = true;
            this.flightTicks = LANDING_GRACE_TICKS + 1;
            entity.setVelocity(Vec3d.ZERO);
            this.adoptTicks = 0;
        }
    }
    //endregion

    // Server: the rider has the Flying effect exactly while flying
    private void updateRiderEffect(E entity, @Nullable PlayerEntity rider) {
        if (this.config.riderEffect == null) return;
        RegistryEntry<StatusEffect> effect = this.config.riderEffect.get();
        PlayerEntity wanted = this.flying ? rider : null;

        if (this.effectHolder != null && this.effectHolder != wanted) {
            this.effectHolder.removeStatusEffect(effect);
            this.effectHolder = null;
        }
        if (wanted != null) {
            StatusEffectInstance current = wanted.getStatusEffect(effect);
            if (current == null || current.getDuration() < EFFECT_TICKS / 3) {
                wanted.addStatusEffect(new StatusEffectInstance(effect, EFFECT_TICKS, 0, true, false, true));
            }
            this.effectHolder = wanted;
        }
    }
}
