package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.effect.ModEffects;
import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.RiderKey;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.block.Block;
import net.minecraft.block.BlockState;
import net.minecraft.block.ShapeContext;
import net.minecraft.entity.MovementType;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.effect.StatusEffect;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.registry.tag.TagKey;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.shape.VoxelShape;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * Climbs walls like a spider. No wall pathfinding: pair it with {@code .navigation(SpiderNavigation::new)}
 * so the AI walks straight at targets it can't path to.
 * <ul>
 *     <li>Which blocks: everything by default; {@code only(...)} is a whitelist, {@code except(...)} a blacklist.</li>
 *     <li>Never climbs while touching water.</li>
 *     <li><b>AI</b>: pushing against a wall starts the climb; it climbs while pushing, clings when stopped and
 *     goes down when its path target is below. Goals can force a direction with {@link #setVertical}.</li>
 *     <li><b>Ridden</b> (climb mode): the climb key ({@code RiderKey.CLIMB}, R by default) with a wall in front
 *     grabs it; pressing it again lets go (drops straight down). Space keeps jumping normally, so the mount
 *     can jump at a wall and grab it in the air; on the wall there is no jump bar. Touching the floor after leaving it ends climb mode. While in climb mode the rider gets the
 *     Climbing effect (an indicator only).
 *     <ul>
 *         <li>W always climbs up, S always climbs down, wherever the rider looks. No key = cling.</li>
 *         <li>A / D move along the wall towards the camera's left / right. Looking along the wall
 *         (camera nearly parallel to it), they fall back to left / right as seen facing the wall. At an inside corner it
 *         grabs the other wall and keeps going; at an outside corner it falls (optional wrap, see
 *         {@link Builder#wrapOuterCorners}).</li>
 *         <li>Grabbing the wall again while falling cancels the fall damage.</li>
 *     </ul></li>
 *     <li>With a FlyingTrait: grabbing a wall ends the flight, and Space while climbing takes off.</li>
 *     <li>Synced wall direction for animations and renderers: {@link #isClimbing}, {@link #getWallDirection},
 *     {@link #getClimbProgress}, {@link #getTiltWall} (see {@code ClimbingRenderHelper}).</li>
 * </ul>
 * The synced key (BYTE) is declared by the entity class, like SittableTrait's.
 */
public final class ClimberTrait<E extends MobEntity> implements CreatureTrait<E> {
    /** Degrees below the horizon at which a rider counts as "looking down". */
    private static final int ADOPT_WINDOW = 40;
    private static final String WALL_KEY = "ClimbingWall";
    private static final String CLIMB_MODE_KEY = "ClimbMode";

    /** Below this, the camera's left/right is too close to the wall's normal to pick a side: facing-wall rule. */
    private static final double CAMERA_SIDE_MIN_DOT = 0.3;
    private static final double WALL_PROBE = 0.05;    // how close a wall must be to hold on to it
    private static final double WALL_PUSH = 0.05;     // ridden: keeps pressing into the wall
    private static final float PROGRESS_STEP = 0.25F; // client: 4 ticks to tilt fully onto / off the wall
    private static final int EFFECT_TICKS = 60;       // rider effect, refreshed while climbing (expires on its own if anything goes wrong)
    private static final int REGRAB_TICKS = 40;       // AI: after letting go near the floor, no new climb for this long
    private static final double DROP_HEIGHT = 2.0;    // AI climbing down: lets go and drops when the floor is closer than this
    private static final int STUCK_TICKS = 10;        // AI: pressed against a wall without moving this long = climb anyway
    private static final double STUCK_SPEED = 0.03;   // AI: horizontal blocks per tick below which it counts as not moving

    /** Vertical movement on the wall. */
    public enum Vertical {
        /** Decided by the creature: rider input when ridden, otherwise its AI movement. */
        AUTO,
        UP,
        DOWN,
        /** Clings in place. */
        HOLD
    }

    private final Config<E> config;
    private boolean climbing;
    private @Nullable Direction wall;
    private Vertical vertical = Vertical.AUTO;
    // Ridden climb mode (toggled with the climb key)
    private boolean climbMode;
    private boolean leftGround;
    private @Nullable PlayerEntity effectHolder;
    // Client: right after loading, the rider's client takes climb mode over from the server (saved state)
    private int adoptTicks = ADOPT_WINDOW;
    // AI: ticks left before it may grab a wall again (after climbing down to the floor)
    private int regrabCooldown;
    // AI: started climbing down; keeps going to the floor even if its goal stops moving it
    private boolean descending;
    // AI: ticks pressed against a wall without getting anywhere (see STUCK_TICKS)
    private int stuckTicks;
    private double lastX;
    private double lastZ;
    // Client, for model tilting
    private float climbProgress;
    private float lastClimbProgress;
    private @Nullable Direction tiltWall;

    private ClimberTrait(Config<E> config) {
        this.config = config;
    }

    //region BUILDER
    /** @param key synced key declared by the entity class (BYTE) */
    public static <E extends MobEntity> Builder<E> builder(TrackedData<Byte> key) {
        return new Builder<>(key);
    }

    private record Config<E extends MobEntity>(TrackedData<Byte> key, List<Predicate<BlockState>> only,
                                               List<Predicate<BlockState>> except, double climbSpeed,
                                               boolean clingWhenIdle, boolean wrapOuterCorners, Predicate<E> when,
                                               @Nullable Supplier<RegistryEntry<StatusEffect>> riderEffect) {
        boolean canClimb(BlockState state) {
            for (Predicate<BlockState> rule : this.except) {
                if (rule.test(state)) return false;
            }
            if (this.only.isEmpty()) return true;
            for (Predicate<BlockState> rule : this.only) {
                if (rule.test(state)) return true;
            }
            return false;
        }
    }

    public static final class Builder<E extends MobEntity> {
        private final TrackedData<Byte> key;
        private final List<Predicate<BlockState>> only = new ArrayList<>();
        private final List<Predicate<BlockState>> except = new ArrayList<>();
        private double climbSpeed = 0.12;
        private boolean clingWhenIdle = true;
        private boolean wrapOuterCorners = false;
        private Predicate<E> when = entity -> true;
        private @Nullable Supplier<RegistryEntry<StatusEffect>> riderEffect = () -> ModEffects.CLIMBING;

        private Builder(TrackedData<Byte> key) {
            this.key = key;
        }

        /** Whitelist: only climbs these blocks (several calls add up). */
        public Builder<E> only(TagKey<Block> blocks) {
            return this.only(state -> state.isIn(blocks));
        }

        public Builder<E> only(Predicate<BlockState> blocks) {
            this.only.add(blocks);
            return this;
        }

        /** Blacklist: never climbs these blocks (several calls add up). Wins over the whitelist. */
        public Builder<E> except(TagKey<Block> blocks) {
            return this.except(state -> state.isIn(blocks));
        }

        public Builder<E> except(Predicate<BlockState> blocks) {
            this.except.add(blocks);
            return this;
        }

        /** Climbing speed in blocks per tick, up, down and sideways (vanilla spider: ~0.12 = 2.4 blocks/s). */
        public Builder<E> climbSpeed(double blocksPerTick) {
            this.climbSpeed = blocksPerTick;
            return this;
        }

        /** AI: true (default) stays in place on the wall when not moving; false slides down like a spider. */
        public Builder<E> clingWhenIdle(boolean cling) {
            this.clingWhenIdle = cling;
            return this;
        }

        /**
         * EXPERIMENTAL, off by default, untested: ridden, moving sideways past the edge of a wall goes round
         * the outside corner onto the side of the wall instead of falling.
         */
        public Builder<E> wrapOuterCorners(boolean wrap) {
            this.wrapOuterCorners = wrap;
            return this;
        }

        /** Extra rule, e.g. {@code creature -> !creature.isBaby()}. */
        public Builder<E> when(Predicate<E> rule) {
            this.when = rule;
            return this;
        }

        /** Effect shown to the rider in climb mode (default: Climbing). Null for none. */
        public Builder<E> riderEffect(@Nullable Supplier<RegistryEntry<StatusEffect>> effect) {
            this.riderEffect = effect;
            return this;
        }

        public TraitSpec<E> spec() {
            Config<E> config = new Config<>(this.key, List.copyOf(this.only), List.copyOf(this.except),
                    this.climbSpeed, this.clingWhenIdle, this.wrapOuterCorners, this.when, this.riderEffect);
            return new TraitSpec<>() {
                @Override
                public CreatureTrait<E> create(E entity) {
                    return new ClimberTrait<>(config);
                }

                @Override
                public void initDataTracker(DataTracker.Builder builder) {
                    builder.add(config.key, (byte) 0);
                }
            };
        }
    }
    //endregion

    //region STATE
    /** Forces the vertical movement (goals, mount logic...). Back to AUTO to let the creature decide. */
    public void setVertical(Vertical vertical) {
        this.vertical = vertical;
    }

    public Vertical getVertical() {
        return this.vertical;
    }

    /** Ridden: true while climb mode is on (toggled by the rider with the climb key). */
    public boolean isInClimbMode() {
        return this.climbMode;
    }

    /** Ends ridden climb mode without touching the movement (e.g. FlyingTrait taking off from the wall). */
    public void exitClimbMode() {
        this.climbMode = false;
        this.stop();
    }

    /** True while on a wall. Works on both sides (synced). Also tells vanilla physics it is climbing. */
    @Override
    public boolean isClimbing(E entity) {
        if (this.simulates(entity)) {
            return this.climbing;
        }
        return entity.getDataTracker().get(this.config.key) != 0;
    }

    /** Direction of the wall it is on (from the creature towards the wall), or null. Works on both sides. */
    public @Nullable Direction getWallDirection(E entity) {
        if (this.simulates(entity)) {
            return this.climbing ? this.wall : null;
        }
        byte value = entity.getDataTracker().get(this.config.key);
        return value == 0 ? null : Direction.fromHorizontalQuarterTurns(value - 1);
    }

    /** Client: wall to tilt the model towards. Keeps the last wall while the tilt fades out after climbing. */
    public @Nullable Direction getTiltWall() {
        return this.climbProgress > 0.0F || this.lastClimbProgress > 0.0F ? this.tiltWall : null;
    }

    /** Client: 0 = not climbing, 1 = fully on the wall, smoothed over a few ticks (for model tilting). */
    public float getClimbProgress(float tickDelta) {
        return MathHelper.lerp(tickDelta, this.lastClimbProgress, this.climbProgress);
    }

    // The side that moves the entity: the server, or the client of the player riding it
    private boolean simulates(E entity) {
        return !entity.getEntityWorld().isClient() || entity.isLogicalSideForUpdatingMovement();
    }

    @SuppressWarnings("unchecked")
    private @Nullable FlyingTrait<E> flying(E entity) {
        return CreatureHost.traitOf(entity, FlyingTrait.class);
    }

    private static @Nullable PlayerEntity riderOf(MobEntity entity) {
        return entity.getControllingPassenger() instanceof PlayerEntity player ? player : null;
    }
    //endregion

    //region HOOKS
    @Override
    public void tick(E entity) {
        World world = entity.getEntityWorld();
        if (world.isClient() && this.adoptTicks > 0) {
            this.adoptSavedClimb(entity);
        }
        if (this.simulates(entity)) {
            this.updateClimbing(entity);
            if (this.climbing) {
                // No fall damage from the way down the wall. Also on the server for ridden mounts,
                // whose movement comes from the rider's client
                entity.onLanding();
            }
            if (!world.isClient()) {
                byte value = this.climbing && this.wall != null ? (byte) (this.wall.getHorizontalQuarterTurns() + 1) : 0;
                entity.getDataTracker().set(this.config.key, value);
                this.updateRiderEffect(entity);
            }
        }
        if (world.isClient()) {
            this.lastClimbProgress = this.climbProgress;
            Direction current = this.getWallDirection(entity);
            if (current != null) {
                this.tiltWall = current;
            }
            float target = current != null ? 1.0F : 0.0F;
            this.climbProgress = MathHelper.clamp(this.climbProgress + Math.signum(target - this.climbProgress) * PROGRESS_STEP, 0.0F, 1.0F);
        }
    }

    // Climb key (R by default): grab the wall in front / let go. Runs on the rider's client and on the server
    @Override
    public boolean onRiderKey(E entity, PlayerEntity rider, RiderKey key) {
        if (key != RiderKey.CLIMB || riderOf(entity) != rider) {
            return false;
        }
        if (this.climbMode) {
            this.letGo(entity);
            return true;
        }
        Direction front = entity.getHorizontalFacing();
        if (entity.isTouchingWater() || !this.config.when.test(entity)
                || !this.touchesClimbable(entity, probe(entity.getBoundingBox(), front))) {
            return false; // no climbable wall in front
        }
        FlyingTrait<E> flying = this.flying(entity);
        if (flying != null) {
            flying.stopFlying(entity); // grabbing the wall ends the flight
        }
        this.climbMode = true;
        this.leftGround = !entity.isOnGround();
        this.climbing = true;
        this.wall = front;
        entity.setVelocity(Vec3d.ZERO);
        entity.onLanding(); // grabbing the wall while falling cancels the fall
        return true;
    }

    // Horse-like mounts: no jump bar / horse jump on the wall (Space there is for FlyingTrait's take-off).
    // Read on the rider's client (InGameHud bar + jump charging go through JumpingMount.canJump) and on the server
    @Override
    public boolean allowsMountJump(E entity) {
        return !this.climbMode;
    }

    // Ridden in climb mode, or AI going down the wall: the trait moves the creature itself
    @Override
    public boolean travel(E entity, Vec3d movementInput) {
        PlayerEntity rider = riderOf(entity);
        if (rider == null && !this.climbMode) {
            return this.travelAiDown(entity, movementInput);
        }
        if (!this.climbMode || !this.climbing || this.wall == null || rider == null) {
            return false;
        }

        Vertical direction = this.resolveVertical(entity, rider, movementInput);
        double vy = this.verticalSpeed(direction);
        if (entity.isOnGround() && vy < 0.0) {
            vy = 0.0;
        }

        // A / D: towards the camera's left / right, along the wall (sideways input > 0 = left)
        Direction side = this.sideFromCamera(rider, movementInput.x);
        double lateral = side != null ? this.config.climbSpeed : 0.0;

        Vec3d before = entity.getEntityPos();
        Vec3d motion = new Vec3d(this.wall.getOffsetX() * WALL_PUSH, vy, this.wall.getOffsetZ() * WALL_PUSH);
        if (side != null) {
            motion = motion.add(side.getOffsetX() * lateral, 0.0, side.getOffsetZ() * lateral);
        }
        entity.move(MovementType.SELF, motion);
        entity.setVelocity(0.0, vy, 0.0);
        entity.onLanding();

        if (side != null) {
            double moved = entity.getEntityPos().subtract(before).dotProduct(Vec3d.of(side.getVector()));
            if (moved < lateral * 0.5 && this.touchesClimbable(entity, probe(entity.getBoundingBox(), side))) {
                this.wall = side; // inside corner: the blocking wall becomes the wall, keep going the same way
            } else if (!this.touchesClimbable(entity, probe(entity.getBoundingBox(), this.wall))) {
                // Outside corner: falls (tick ends climb mode), unless wrapping is on and works
                if (this.config.wrapOuterCorners) {
                    this.wrapOuterCorner(entity, side);
                }
            }
        }
        return true;
    }

    /**
     * AI on the wall with its target below (or a goal forcing DOWN): climbs straight down, pressed against the
     * wall. Left to vanilla, its walking towards the target pulls it off the wall (it falls) or its path leads
     * up and over the top. Back on the floor it lets go and walks on normally.
     */
    private boolean travelAiDown(E entity, Vec3d movementInput) {
        if (!this.climbing || this.wall == null) {
            return false;
        }
        if (this.aiWantsDown(entity, movementInput)) {
            this.descending = true;
        } else if (this.vertical != Vertical.AUTO || movementInput.horizontalLengthSquared() > 1.0E-4
                || !entity.getNavigation().isIdle()) {
            this.descending = false; // a goal set the direction, or it heads somewhere that isn't below
        }
        // Otherwise it was going down and its goal stopped moving it (e.g. the lure is within ~2.5 blocks,
        // or SpiderNavigation gives up right above the target): it finishes the descent to the floor
        if (!this.descending) {
            return false;
        }
        if (entity.isOnGround() || this.heightAboveFloor(entity) < DROP_HEIGHT) {
            // Near the floor: lets go and drops the rest (no fall damage from under 3 blocks), then walks to the
            // target. Still next to the wall, so it doesn't grab it again for a moment
            this.stop();
            this.regrabCooldown = REGRAB_TICKS;
            entity.setVelocity(0.0, Math.min(entity.getVelocity().y, 0.0), 0.0);
            return false;
        }
        double vy = -this.config.climbSpeed;
        entity.move(MovementType.SELF, new Vec3d(this.wall.getOffsetX() * WALL_PUSH, vy, this.wall.getOffsetZ() * WALL_PUSH));
        entity.setVelocity(0.0, vy, 0.0);
        entity.onLanding();
        return true;
    }

    private boolean aiWantsDown(E entity, Vec3d movementInput) {
        if (this.vertical != Vertical.AUTO) {
            return this.vertical == Vertical.DOWN;
        }
        // Following a path whose target is below
        BlockPos target = entity.getNavigation().isIdle() ? null : entity.getNavigation().getTargetPos();
        if (target != null && target.getY() < entity.getBlockY()) {
            return true;
        }
        // No path (SpiderNavigation then walks straight at the target through the move control, and the
        // navigation reports idle): the move control is pushing it this tick towards a point below
        return movementInput.horizontalLengthSquared() > 1.0E-4
                && entity.getMoveControl().getTargetY() < entity.getY() - 0.5;
    }

    // AI walking against the wall: replaces vanilla's fixed climbing speed
    @Override
    public void afterTravel(E entity, Vec3d movementInput) {
        if (!this.climbing || this.climbMode) return;

        Vertical direction = this.resolveVertical(entity, null, movementInput);
        if (direction == Vertical.AUTO) {
            return; // vanilla: slow slide down
        }
        Vec3d velocity = entity.getVelocity();
        if (entity.isOnGround() && direction != Vertical.UP) {
            // At the foot of the wall: don't let vanilla's climbing push lift it when it wants down
            if (direction == Vertical.DOWN && velocity.y > 0.0) {
                entity.setVelocity(velocity.x, 0.0, velocity.z);
            }
            return;
        }
        entity.setVelocity(velocity.x, this.verticalSpeed(direction), velocity.z);
    }
    //endregion

    //region SAVE
    // The wall and climb mode are saved, so a creature left on a wall (ridden or not) is still there after loading
    @Override
    public void write(E entity, WriteView view) {
        if (this.climbing && this.wall != null) {
            view.putByte(WALL_KEY, (byte) (this.wall.getHorizontalQuarterTurns() + 1));
            view.putBoolean(CLIMB_MODE_KEY, this.climbMode);
        }
    }

    @Override
    public void read(E entity, ReadView view) {
        byte value = view.getByte(WALL_KEY, (byte) 0);
        if (value != 0) {
            this.climbing = true;
            this.wall = Direction.fromHorizontalQuarterTurns(value - 1);
            this.climbMode = view.getBoolean(CLIMB_MODE_KEY, false);
            this.leftGround = true;
            entity.getDataTracker().set(this.config.key, value);
        }
    }

    /**
     * Client, first ticks only: a ridden mount moves from its rider's client, which starts with no climb
     * state after loading. If the server says it is on a wall, take climb mode over from it.
     */
    private void adoptSavedClimb(E entity) {
        if (!entity.isLogicalSideForUpdatingMovement() || this.climbMode) {
            if (this.climbMode) this.adoptTicks = 0;
            else this.adoptTicks--;
            return;
        }
        this.adoptTicks--;
        byte value = entity.getDataTracker().get(this.config.key);
        if (value != 0 && riderOf(entity) != null) {
            this.climbMode = true;
            this.climbing = true;
            this.wall = Direction.fromHorizontalQuarterTurns(value - 1);
            this.leftGround = true;
            entity.setVelocity(Vec3d.ZERO);
            this.adoptTicks = 0;
        }
    }
    //endregion

    //region CLIMBING
    private void updateClimbing(E entity) {
        if (entity.isTouchingWater() || entity.hasVehicle() || !this.config.when.test(entity)) {
            this.climbMode = false;
            this.stop();
            return;
        }

        if (riderOf(entity) != null) {
            // Ridden: only climb mode (climb key) climbs
            if (!this.climbMode) {
                this.stop();
                return;
            }
            if (entity.isOnGround()) {
                if (this.leftGround) {
                    this.climbMode = false; // back on the floor
                    this.stop();
                    return;
                }
            } else {
                this.leftGround = true;
            }
            if (this.wall == null || !this.touchesClimbable(entity, probe(entity.getBoundingBox(), this.wall))) {
                // Turned an inside corner (the server only sees the new position), or the wall ended
                this.wall = this.findWall(entity);
                if (this.wall == null) {
                    this.climbMode = false; // outside corner or top: falls / walks on
                    this.stop();
                    return;
                }
            }
            this.climbing = true;
            return;
        }

        // AI: starts by pushing against a wall (like spiders), but only when it wants to go up, or is stuck
        // against the wall; then it holds on while the wall is there
        this.climbMode = false;
        if (this.regrabCooldown > 0) {
            this.regrabCooldown--;
        }
        this.updateStuck(entity);
        if (!this.climbing && (!entity.horizontalCollision || this.regrabCooldown > 0 || !this.aiMayStartClimb(entity))) {
            this.stop();
            return;
        }
        if (this.climbing && entity.isOnGround() && (!entity.horizontalCollision || !this.aiMayStartClimb(entity))) {
            this.stop(); // back on the ground, or only rubbing along the wall on its way somewhere else
            return;
        }
        this.wall = this.findWall(entity);
        this.climbing = this.wall != null;
    }

    /**
     * AI: may a wall it bumps into start a climb? Yes when it is heading up, when nothing is steering it (pushed by
     * a leash, knockback...), or when it has been stuck against the wall for a moment (target behind the wall).
     * No when it is heading somewhere level or below and just rubs a wall on the way (walking along it).
     */
    private boolean aiMayStartClimb(E entity) {
        if (this.vertical != Vertical.AUTO) {
            return this.vertical == Vertical.UP;
        }
        if (this.stuckTicks >= STUCK_TICKS) {
            return true;
        }
        EntityNavigation navigation = entity.getNavigation();
        BlockPos target = navigation.isIdle() ? null : navigation.getTargetPos();
        if (target != null) {
            return target.getY() > entity.getBlockY();
        }
        if (entity.forwardSpeed != 0.0F || entity.sidewaysSpeed != 0.0F) {
            // No path (SpiderNavigation walking straight at its target): where the move control sends it
            return entity.getMoveControl().getTargetY() > entity.getY() + 0.5;
        }
        return true;
    }

    // Distance from its feet down to the floor, checked in 0.25-block steps up to DROP_HEIGHT (beyond: MAX_VALUE)
    private double heightAboveFloor(E entity) {
        World world = entity.getEntityWorld();
        Box box = entity.getBoundingBox().contract(0.05, 0.0, 0.05); // not counting the wall it is pressed against
        for (double down = 0.0; down <= DROP_HEIGHT; down += 0.25) {
            if (!world.isSpaceEmpty(entity, box.offset(0.0, -down - 0.05, 0.0))) {
                return down;
            }
        }
        return Double.MAX_VALUE;
    }

    // AI: counts the ticks it spends pressed against a wall without moving sideways
    private void updateStuck(E entity) {
        double dx = entity.getX() - this.lastX;
        double dz = entity.getZ() - this.lastZ;
        this.lastX = entity.getX();
        this.lastZ = entity.getZ();
        boolean pushing = entity.forwardSpeed != 0.0F || entity.sidewaysSpeed != 0.0F;
        if (!this.climbing && entity.horizontalCollision && pushing && dx * dx + dz * dz < STUCK_SPEED * STUCK_SPEED) {
            this.stuckTicks++;
        } else {
            this.stuckTicks = 0;
        }
    }

    private void stop() {
        this.climbing = false;
        this.wall = null;
        this.descending = false;
    }

    private void letGo(E entity) {
        this.climbMode = false;
        this.stop();
        Vec3d velocity = entity.getVelocity();
        entity.setVelocity(0.0, Math.min(velocity.y, 0.0), 0.0); // drops straight down
    }

    // Server: the rider has the Climbing effect exactly while climb mode is on
    private void updateRiderEffect(E entity) {
        if (this.config.riderEffect == null) return;
        RegistryEntry<StatusEffect> effect = this.config.riderEffect.get();
        PlayerEntity wanted = this.climbMode ? riderOf(entity) : null;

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

    /**
     * The vertical movement to apply: a forced one, else the rider's input, else the AI's.
     * Returns AUTO for "leave vanilla alone" (slow slide down).
     */
    private Vertical resolveVertical(E entity, @Nullable PlayerEntity rider, Vec3d movementInput) {
        if (this.vertical != Vertical.AUTO) {
            return this.vertical;
        }
        if (rider != null) {
            double forward = movementInput.z;
            if (Math.abs(forward) < 1.0E-3) {
                return Vertical.HOLD;
            }
            return forward > 0.0 ? Vertical.UP : Vertical.DOWN; // W up, S down, wherever the rider looks
        }
        if (entity.horizontalCollision) {
            return Vertical.UP;
        }
        BlockPos target = entity.getNavigation().isIdle() ? null : entity.getNavigation().getTargetPos();
        if (target != null && target.getY() < entity.getBlockY()) {
            return Vertical.DOWN;
        }
        return this.config.clingWhenIdle ? Vertical.HOLD : Vertical.AUTO;
    }

    /**
     * The wall direction (along the wall) that A / D move to: the camera's left / right projected onto the
     * wall. Null when no sideways key is pressed.
     */
    private @Nullable Direction sideFromCamera(PlayerEntity rider, double sideways) {
        if (Math.abs(sideways) < 1.0E-3 || this.wall == null) {
            return null;
        }
        Direction left = this.wall.rotateYCounterclockwise(); // left as seen facing the wall
        float yaw = rider.getYaw() * MathHelper.RADIANS_PER_DEGREE;
        // Camera's right in the world (yaw 0 looks south, +Z; its right is west, -X)
        Vec3d cameraRight = new Vec3d(-MathHelper.cos(yaw), 0.0, -MathHelper.sin(yaw));
        Vec3d wanted = sideways > 0.0 ? cameraRight.multiply(-1.0) : cameraRight; // A = left, D = right
        double dot = wanted.dotProduct(Vec3d.of(left.getVector()));
        if (Math.abs(dot) < CAMERA_SIDE_MIN_DOT) {
            return sideways > 0.0 ? left : left.getOpposite(); // looking along the wall: facing-wall rule
        }
        return dot > 0.0 ? left : left.getOpposite();
    }

    private double verticalSpeed(Vertical direction) {
        return switch (direction) {
            case UP -> this.config.climbSpeed;
            case DOWN -> -this.config.climbSpeed;
            default -> 0.0;
        };
    }

    /**
     * EXPERIMENTAL (only with {@code wrapOuterCorners(true)}): it moved sideways past the edge of the wall.
     * Steps into the space where the wall was and grabs the side of the wall block. Puts it back if that fails.
     */
    private boolean wrapOuterCorner(E entity, Direction movingTowards) {
        Direction oldWall = this.wall;
        if (oldWall == null) return false;
        Vec3d start = entity.getEntityPos();
        double step = entity.getWidth() * 0.5 + WALL_PROBE * 2;
        entity.move(MovementType.SELF, new Vec3d(oldWall.getOffsetX() * step, 0.0, oldWall.getOffsetZ() * step));

        Direction newWall = movingTowards.getOpposite(); // the side face of the block we just passed
        if (this.touchesClimbable(entity, probe(entity.getBoundingBox(), newWall))) {
            this.wall = newWall;
            return true;
        }
        entity.setPosition(start);
        return false;
    }

    /** The side touching a climbable block, facing direction first. Null if there is none. */
    private @Nullable Direction findWall(E entity) {
        Box box = entity.getBoundingBox();
        Direction facing = entity.getHorizontalFacing();
        if (this.touchesClimbable(entity, probe(box, facing))) {
            return facing;
        }
        for (Direction direction : Direction.Type.HORIZONTAL) {
            if (direction != facing && this.touchesClimbable(entity, probe(box, direction))) {
                return direction;
            }
        }
        return null;
    }

    // Thin slice next to one side of the hitbox (a little above the feet, so the floor doesn't count)
    private static Box probe(Box box, Direction side) {
        double minY = box.minY + 0.05;
        return switch (side) {
            case NORTH -> new Box(box.minX, minY, box.minZ - WALL_PROBE, box.maxX, box.maxY, box.minZ);
            case SOUTH -> new Box(box.minX, minY, box.maxZ, box.maxX, box.maxY, box.maxZ + WALL_PROBE);
            case WEST -> new Box(box.minX - WALL_PROBE, minY, box.minZ, box.minX, box.maxY, box.maxZ);
            default -> new Box(box.maxX, minY, box.minZ, box.maxX + WALL_PROBE, box.maxY, box.maxZ);
        };
    }

    private boolean touchesClimbable(E entity, Box probe) {
        World world = entity.getEntityWorld();
        ShapeContext context = ShapeContext.of(entity);
        for (BlockPos pos : BlockPos.iterate(
                MathHelper.floor(probe.minX), MathHelper.floor(probe.minY), MathHelper.floor(probe.minZ),
                MathHelper.floor(probe.maxX), MathHelper.floor(probe.maxY), MathHelper.floor(probe.maxZ))) {
            BlockState state = world.getBlockState(pos);
            if (state.isAir() || !this.config.canClimb(state)) continue;
            VoxelShape shape = state.getCollisionShape(world, pos, context);
            for (Box part : shape.getBoundingBoxes()) {
                if (part.offset(pos).intersects(probe)) return true;
            }
        }
        return false;
    }
    //endregion
}
