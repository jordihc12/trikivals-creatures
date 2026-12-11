package com.jordi.trikivalscreatures.entity.core.trait.mount;

import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitContainer;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.component.DataComponentTypes;
import net.minecraft.component.type.EquippableComponent;
import net.minecraft.entity.Dismounting;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.NoPenaltyTargeting;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.passive.AbstractHorseEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemConvertible;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Arm;
import net.minecraft.util.Hand;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.Box;
import net.minecraft.util.math.Direction;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.World;
import net.minecraft.world.event.GameEvent;
import org.jetbrains.annotations.Nullable;

import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.function.BiPredicate;

/**
 * Saddle slot (any mob can wear a saddle since 1.21.5). Works on any creature base ({@code ModAnimalCreature},
 * {@code ModTameableCreature}, {@code ModWaterAnimalCreature}); not on vanilla horses
 * ({@code AbstractHorseEntity}), which have their own riding.
 * <ul>
 *     <li><b>Saddle</b> ({@code saddle}, {@code rideWithoutSaddle}):
 *     <ul>
 *         <li>saddle set, rideWithoutSaddle false: the saddle is needed to get on, and gives control.</li>
 *         <li>saddle set, rideWithoutSaddle true: get on bare-back, no control until saddled (like a horse).</li>
 *         <li>saddle null, rideWithoutSaddle true: get on and steer with no saddle at all.</li>
 *         <li>saddle null, rideWithoutSaddle false: invalid, fails at startup.</li>
 *     </ul>
 *     Right click with the saddle puts it on; shears take it off (vanilla, nobody riding). It drops when the
 *     creature dies. With the vanilla saddle item, add the entity type to vanilla's {@code can_equip_saddle}
 *     tag (datagen) so dispensers and the vanilla equip code accept it too.</li>
 *     <li><b>Getting on / off</b>: right click (empty hand or any item no earlier trait used) to get on, sneak
 *     to get off (on the side of your seat, at a safe spot). Babies can't be ridden. Other traits can stop it
 *     being saddled for now ({@code allowsSaddling}, e.g. BuckingTrait while untamed). Add this trait
 *     <b>after</b> traits that use items on right click (breeding food, taming...), so they still work.</li>
 *     <li><b>Who</b>: {@code when((creature, player) -> ...)} for getting on, steering and taking the saddle
 *     off, e.g. {@link #ownerOnly()} or {@link #tamedOnly()}.</li>
 *     <li><b>Rider who can't steer</b> (bare-back, no steering item, back seat only, or another trait says no,
 *     e.g. BuckingTrait while untamed): stays on while the creature wanders around on its own
 *     ({@code wanderSpeed}). Only BuckingTrait throws riders off.</li>
 *     <li><b>Steering</b>: W / S / A / D like a horse (backwards and sideways slower), turning with the rider.
 *     {@code steerWith(item)}: the rider must hold that item to steer (pig style); {@code autoForward(true)}
 *     makes it walk forward on its own towards where the rider looks (like a pig with a carrot on a stick).</li>
 *     <li><b>Speed</b>: no sprint. Ridden speed = movement speed attribute x {@code speedMultiplier}.</li>
 *     <li><b>Jump</b>: {@code CHARGED} (horse jump bar, uses the jump strength attribute), {@code SIMPLE}
 *     (Space jumps straight away, like a player), {@code NONE}. Other traits can block it
 *     ({@code allowsMountJump}, e.g. FlyingTrait while flying) or take it ({@code onRiderJump}).</li>
 *     <li><b>Seats</b>: see {@link SeatLayout} (ordered or fixed). Default: one driver seat at the entity
 *     type's passenger attachment.</li>
 * </ul>
 * ClimberTrait and FlyingTrait work with it as they do on horse-like mounts (they follow whoever steers).
 */
public final class MountTrait<E extends MobEntity> implements CreatureTrait<E> {
    private static final String SEAT_KEY_PREFIX = "MountSeat";
    private static final int CLICK_MEMORY_TICKS = 10;    // the click spot is used if the rider gets on this soon after
    private static final float SIMPLE_JUMP_STRENGTH = 1.0F;
    private static final float CHARGED_FORWARD_BOOST = 0.4F; // like the horse jump
    private static final int WANDER_CHANCE = 20;               // 1 in N ticks it picks a new spot when idle (~1 s)

    /** How the mount jumps when ridden. */
    public enum Jump {
        /** Horse jump bar: hold Space to charge, release to jump (forward boost when moving forward). */
        CHARGED,
        /** Space jumps straight away, like a player. */
        SIMPLE,
        /** Can't jump while ridden (it still steps up blocks, see the step height attribute). */
        NONE
    }

    private final Config<E> config;
    private float pendingJump;                  // rider's client: charged jump waiting to happen on the ground
    private final int[] occupants;              // fixed seats (server): entity id per seat, -1 = empty
    private @Nullable String parsedOccupants;   // fixed seats (client): last synced value read
    private final Map<UUID, Integer> rememberedSeats = new HashMap<>(); // fixed seats: from the save
    private @Nullable UUID clickPlayer;
    private Vec3d clickPos = Vec3d.ZERO;
    private int clickAge;

    private MountTrait(Config<E> config) {
        this.config = config;
        this.occupants = new int[config.seats.size()];
        Arrays.fill(this.occupants, -1);
    }

    //region BUILDER
    public static <E extends MobEntity> Builder<E> builder() {
        return new Builder<>();
    }

    /** Rule: only its owner (tameable creatures). */
    public static <E extends MobEntity> BiPredicate<E, PlayerEntity> ownerOnly() {
        return (creature, player) -> creature instanceof TameableEntity tameable && tameable.isOwner(player);
    }

    /** Rule: anyone, once it is tamed (tameable creatures). */
    public static <E extends MobEntity> BiPredicate<E, PlayerEntity> tamedOnly() {
        return (creature, player) -> creature instanceof TameableEntity tameable && tameable.isTamed();
    }

    private record Config<E extends MobEntity>(@Nullable ItemConvertible saddle, boolean rideWithoutSaddle,
                                               double speedMultiplier, Jump jump, @Nullable SoundEvent jumpSound,
                                               @Nullable ItemConvertible steerItem, boolean autoForward,
                                               BiPredicate<E, PlayerEntity> rule, SeatLayout seats, double wanderSpeed) {}

    public static final class Builder<E extends MobEntity> {
        private @Nullable ItemConvertible saddle = Items.SADDLE;
        private boolean rideWithoutSaddle = false;
        private double speedMultiplier = 1.0;
        private Jump jump = Jump.CHARGED;
        private @Nullable SoundEvent jumpSound;
        private @Nullable ItemConvertible steerItem;
        private boolean autoForward = false;
        private BiPredicate<E, PlayerEntity> rule = (creature, player) -> true;
        private SeatLayout seats = SeatLayout.single();
        private double wanderSpeed = 1.0;

        private Builder() {}

        /** Saddle item (default: the vanilla saddle). Null = no saddle needed at all (then rideWithoutSaddle must be true). */
        public Builder<E> saddle(@Nullable ItemConvertible saddle) {
            this.saddle = saddle;
            return this;
        }

        /** True: you can get on without a saddle (you only steer once it is saddled, if it uses one). Default false. */
        public Builder<E> rideWithoutSaddle(boolean allowed) {
            this.rideWithoutSaddle = allowed;
            return this;
        }

        /** Ridden speed = movement speed attribute x this. Default 1. */
        public Builder<E> speedMultiplier(double multiplier) {
            this.speedMultiplier = multiplier;
            return this;
        }

        /** How it jumps when ridden. Default CHARGED (horse jump bar). */
        public Builder<E> jump(Jump jump) {
            this.jump = jump;
            return this;
        }

        /** Sound of a charged jump (e.g. {@code SoundEvents.ENTITY_HORSE_JUMP}). Default none. */
        public Builder<E> jumpSound(@Nullable SoundEvent sound) {
            this.jumpSound = sound;
            return this;
        }

        /** The rider must hold this item (either hand) to steer, like a pig's carrot on a stick. */
        public Builder<E> steerWith(@Nullable ItemConvertible item) {
            this.steerItem = item;
            return this;
        }

        /** True: walks forward on its own towards where the rider looks (pig style). Default false (W / S / A / D). */
        public Builder<E> autoForward(boolean autoForward) {
            this.autoForward = autoForward;
            return this;
        }

        /**
         * Who can get on, steer and take the saddle off (with shears), e.g. {@link #ownerOnly()}.
         * Default: anyone.
         */
        public Builder<E> when(BiPredicate<E, PlayerEntity> rule) {
            this.rule = rule;
            return this;
        }

        /** The seats (default: one driver seat at the vanilla position). See {@link SeatLayout}. */
        public Builder<E> seats(SeatLayout seats) {
            this.seats = seats;
            return this;
        }

        /** Speed factor when it wanders with a rider who can't steer (x the movement speed attribute). Default 1. */
        public Builder<E> wanderSpeed(double speed) {
            this.wanderSpeed = speed;
            return this;
        }

        public TraitSpec<E> spec() {
            if (this.saddle == null && !this.rideWithoutSaddle) {
                throw new IllegalStateException("MountTrait: saddle(null) needs rideWithoutSaddle(true), "
                        + "otherwise nobody could ever get on");
            }
            if (this.seats.driverSeat() < 0) {
                throw new IllegalStateException("MountTrait: the seat layout needs a driver seat (Seat.driver(...))");
            }
            Config<E> config = new Config<>(this.saddle, this.rideWithoutSaddle, this.speedMultiplier, this.jump,
                    this.jumpSound, this.steerItem, this.autoForward, this.rule, this.seats, this.wanderSpeed);
            return new TraitSpec<>() {
                @Override
                public CreatureTrait<E> create(E entity) {
                    return new MountTrait<>(config);
                }

                @Override
                public void initDataTracker(DataTracker.Builder builder) {
                    TrackedData<String> key = config.seats.fixedKey();
                    if (key != null) {
                        builder.add(key, "");
                    }
                }
            };
        }
    }
    //endregion

    //region STATE (public, for renderers, goals and other traits)
    /** True when it wears its saddle (synced: equipment is sent to clients). False if it uses no saddle. */
    public boolean isSaddled(E entity) {
        return this.config.saddle != null && entity.getEquippedStack(EquipmentSlot.SADDLE).isOf(this.config.saddle.asItem());
    }

    /** The player steering it right now, or null. Both sides. */
    public @Nullable PlayerEntity getDriver(E entity) {
        return entity.getControllingPassenger() instanceof PlayerEntity player ? player : null;
    }

    /** Seat index of a passenger (see the SeatLayout), or -1. Both sides. */
    public int seatOf(E entity, Entity passenger) {
        List<Entity> passengers = entity.getPassengerList();
        if (this.config.seats.isFixed()) {
            int[] seats = this.occupants(entity);
            for (int i = 0; i < seats.length; i++) {
                if (seats[i] == passenger.getId()) return i;
            }
        }
        // Ordered layout, or a fixed seat not synced yet: by order of getting on
        int index = passengers.indexOf(passenger);
        return index < this.config.seats.size() ? index : -1;
    }

    /** True if a saddle is needed to get on at all (saddle set and rideWithoutSaddle false). */
    public boolean needsSaddleToMount() {
        return this.config.saddle != null && !this.config.rideWithoutSaddle;
    }

    /** True if this player may get on right now (rules, saddle, a free seat). */
    public boolean canMount(E entity, PlayerEntity player) {
        if (entity.isBaby() || !entity.isAlive() || entity.hasPassenger(player) || !this.config.rule.test(entity, player)) {
            return false;
        }
        if (this.config.saddle != null && !this.config.rideWithoutSaddle && !this.isSaddled(entity)) {
            return false;
        }
        return this.hasFreeSeat(entity, player);
    }
    //endregion

    //region SEATS
    private boolean hasFreeSeat(E entity, Entity passenger) {
        int count = entity.getPassengerList().size();
        SeatLayout seats = this.config.seats;
        if (count >= seats.size()) return false;
        boolean player = passenger instanceof PlayerEntity;
        if (!seats.isFixed()) {
            return player || seats.get(count).allowsMobs();
        }
        int[] taken = this.occupants(entity);
        for (int i = 0; i < seats.size(); i++) {
            if (taken[i] < 0 && (player || seats.get(i).allowsMobs())) return true;
        }
        return false;
    }

    // Fixed seats: server = the live array, client = the synced value
    private int[] occupants(E entity) {
        TrackedData<String> key = this.config.seats.fixedKey();
        if (key == null || !entity.getEntityWorld().isClient()) {
            return this.occupants;
        }
        String synced = entity.getDataTracker().get(key);
        if (!synced.equals(this.parsedOccupants)) {
            this.parsedOccupants = synced;
            Arrays.fill(this.occupants, -1);
            String[] parts = synced.isEmpty() ? new String[0] : synced.split(",");
            for (int i = 0; i < parts.length && i < this.occupants.length; i++) {
                try {
                    this.occupants[i] = Integer.parseInt(parts[i]);
                } catch (NumberFormatException ignored) {
                    this.occupants[i] = -1;
                }
            }
        }
        return this.occupants;
    }

    private void syncOccupants(E entity) {
        TrackedData<String> key = this.config.seats.fixedKey();
        if (key == null || entity.getEntityWorld().isClient()) return;
        StringBuilder text = new StringBuilder();
        for (int i = 0; i < this.occupants.length; i++) {
            if (i > 0) text.append(',');
            text.append(this.occupants[i]);
        }
        entity.getDataTracker().set(key, text.toString());
    }

    // Server, fixed seats: picks the seat of someone who just got on
    private int chooseSeat(E entity, Entity passenger) {
        SeatLayout seats = this.config.seats;
        boolean player = passenger instanceof PlayerEntity;
        Integer remembered = this.rememberedSeats.remove(passenger.getUuid());
        if (remembered != null && remembered < seats.size() && this.occupants[remembered] < 0
                && (player || seats.get(remembered).allowsMobs())) {
            return remembered;
        }
        boolean clicked = passenger.getUuid().equals(this.clickPlayer) && entity.age - this.clickAge <= CLICK_MEMORY_TICKS;
        int best = -1;
        double bestDistance = Double.MAX_VALUE;
        for (int i = 0; i < seats.size(); i++) {
            if (this.occupants[i] >= 0 || !(player || seats.get(i).allowsMobs())) continue;
            if (!clicked) return i; // no click spot: the next free seat
            Vec3d seat = this.seatOffset(entity, seats.get(i), this.scaleOf(entity));
            double dx = seat.x - this.clickPos.x;
            double dz = seat.z - this.clickPos.z;
            double distance = dx * dx + dz * dz;
            if (distance < bestDistance) {
                bestDistance = distance;
                best = i;
            }
        }
        return best;
    }

    // Seat position relative to the creature, scaled and turned with it. Vanilla seats: the attachment height only
    private Vec3d seatOffset(E entity, Seat seat, float scale) {
        if (seat.position() == null) {
            return new Vec3d(0.0, entity.getHeight(), 0.0);
        }
        return seat.position().multiply(scale).rotateY(-entity.getYaw() * MathHelper.RADIANS_PER_DEGREE);
    }

    private float scaleOf(E entity) {
        return entity.getScale() * entity.getScaleFactor();
    }

    private @Nullable Entity driverSeatOccupant(E entity) {
        int driverSeat = this.config.seats.driverSeat();
        if (this.config.seats.isFixed()) {
            int id = this.occupants(entity)[driverSeat];
            if (id < 0) return null;
            for (Entity passenger : entity.getPassengerList()) {
                if (passenger.getId() == id) return passenger;
            }
            return null;
        }
        List<Entity> passengers = entity.getPassengerList();
        return driverSeat < passengers.size() ? passengers.get(driverSeat) : null;
    }

    private boolean hasControl(E entity, PlayerEntity player) {
        if (this.config.saddle != null && !this.isSaddled(entity)) return false;
        if (this.config.steerItem != null && !player.isHolding(this.config.steerItem.asItem())) return false;
        return this.config.rule.test(entity, player) && traits(entity).allowsRiderControl(player);
    }

    private static TraitContainer<?> traits(MobEntity entity) {
        return ((CreatureHost) entity).traits();
    }
    //endregion

    //region HOOKS
    @Override
    public void validate(E entity) {
        if (!(entity instanceof CreatureHost)) {
            throw new IllegalStateException(entity.getClass().getSimpleName() + ": MountTrait needs a creature base class");
        }
    }

    // Server: carrying a player who can't steer (bare-back, no steering item, back seat only, untamed...) it walks
    // around on its own with them on, like an untamed horse
    @Override
    public void tick(E entity) {
        if (entity.getEntityWorld().isClient() || !(entity instanceof PathAwareEntity pathAware)) return;
        boolean carried = entity.getControllingPassenger() == null
                && entity.getPassengerList().stream().anyMatch(passenger -> passenger instanceof PlayerEntity);
        if (carried && pathAware.getNavigation().isIdle() && entity.getRandom().nextInt(WANDER_CHANCE) == 0) {
            Vec3d target = NoPenaltyTargeting.find(pathAware, 5, 4);
            if (target != null) {
                pathAware.getNavigation().startMovingTo(target.x, target.y, target.z, this.config.wanderSpeed);
            }
        }
    }

    @Override
    public @Nullable LivingEntity controllingPassenger(E entity) {
        return this.driverSeatOccupant(entity) instanceof PlayerEntity player && this.hasControl(entity, player) ? player : null;
    }

    @Override
    public Optional<ActionResult> interactAt(E entity, PlayerEntity player, Vec3d hitPos, Hand hand) {
        // Remembered for choosing a fixed seat; the normal right click (interact) follows
        this.clickPlayer = player.getUuid();
        this.clickPos = hitPos;
        this.clickAge = entity.age;
        return Optional.empty();
    }

    @Override
    public Optional<ActionResult> interact(E entity, PlayerEntity player, Hand hand) {
        if (player.shouldCancelInteraction() || entity.isBaby() || entity.hasPassenger(player)) {
            return Optional.empty();
        }
        boolean client = entity.getEntityWorld().isClient();
        ItemStack stack = player.getStackInHand(hand);

        // Saddle in hand: put it on
        if (this.config.saddle != null && stack.isOf(this.config.saddle.asItem())
                && entity.getEquippedStack(EquipmentSlot.SADDLE).isEmpty() && entity.isAlive()
                && this.config.rule.test(entity, player) && traits(entity).allowsSaddling()) {
            if (!client) {
                EquippableComponent equippable = stack.get(DataComponentTypes.EQUIPPABLE);
                entity.equipStack(EquipmentSlot.SADDLE, stack.splitUnlessCreative(1, player));
                entity.setDropGuaranteed(EquipmentSlot.SADDLE);
                entity.playSound(equippable != null ? equippable.equipSound().value() : SoundEvents.ENTITY_HORSE_SADDLE.value(),
                        0.5F, 1.0F);
                entity.emitGameEvent(GameEvent.EQUIP, player);
            }
            return Optional.of(ActionResult.SUCCESS);
        }

        // Get on
        if (!this.canMount(entity, player)) {
            return Optional.empty();
        }
        if (!client) {
            player.startRiding(entity);
        }
        return Optional.of(ActionResult.SUCCESS);
    }

    @Override
    public @Nullable Boolean canAddPassenger(E entity, Entity passenger) {
        return this.hasFreeSeat(entity, passenger);
    }

    @Override
    public void onPassengerAdded(E entity, Entity passenger) {
        if (passenger instanceof PlayerEntity) {
            // Look where the mount looks, like getting on a horse
            passenger.setAngles(entity.getYaw(), entity.getPitch());
        }
        if (this.config.seats.isFixed() && !entity.getEntityWorld().isClient()) {
            int seat = this.chooseSeat(entity, passenger);
            if (seat >= 0) {
                this.occupants[seat] = passenger.getId();
                this.syncOccupants(entity);
            }
        }
    }

    @Override
    public void onPassengerRemoved(E entity, Entity passenger) {
        if (!entity.hasControllingPassenger()) {
            this.pendingJump = 0.0F;
        }
        if (this.config.seats.isFixed() && !entity.getEntityWorld().isClient()) {
            for (int i = 0; i < this.occupants.length; i++) {
                if (this.occupants[i] == passenger.getId()) this.occupants[i] = -1;
            }
            this.syncOccupants(entity);
        }
    }

    @Override
    public @Nullable Vec3d passengerAttachment(E entity, Entity passenger, EntityDimensions dimensions, float scale) {
        int seat = this.seatOf(entity, passenger);
        if (seat < 0) return null;
        Seat config = this.config.seats.get(seat);
        if (config.position() == null) return null; // vanilla attachment
        return this.seatOffset(entity, config, scale);
    }

    @Override
    public void afterPassengerMoved(E entity, Entity passenger) {
        if (passenger instanceof LivingEntity living) {
            living.bodyYaw = entity.bodyYaw; // riders face forwards, like on a horse
        }
    }

    @Override
    public @Nullable Vec3d dismountPosition(E entity, LivingEntity passenger) {
        int seat = this.seatOf(entity, passenger);
        double side = seat >= 0 ? this.config.seats.get(seat).side() : 0.0;
        // Yaw + 90 = the creature's right side, yaw - 90 = its left side
        boolean rightFirst = side < -1.0E-3 || (Math.abs(side) <= 1.0E-3 && passenger.getMainArm() == Arm.RIGHT);
        float[] turns = rightFirst ? new float[]{90.0F, -90.0F, 180.0F, 0.0F} : new float[]{-90.0F, 90.0F, 180.0F, 0.0F};
        for (float turn : turns) {
            Vec3d offset = dismountOffset(entity.getWidth(), passenger.getWidth(), entity.getYaw() + turn);
            Vec3d position = this.safeDismountPosition(entity, offset, passenger);
            if (position != null) return position;
        }
        return null; // vanilla: on top of the creature
    }

    // Same as vanilla's Entity.getPassengerDismountOffset (protected)
    private static Vec3d dismountOffset(double vehicleWidth, double passengerWidth, float yaw) {
        double distance = (vehicleWidth + passengerWidth + 1.0E-5F) / 2.0;
        float x = -MathHelper.sin(yaw * MathHelper.RADIANS_PER_DEGREE);
        float z = MathHelper.cos(yaw * MathHelper.RADIANS_PER_DEGREE);
        float max = Math.max(Math.abs(x), Math.abs(z));
        return new Vec3d(x * distance / max, 0.0, z * distance / max);
    }

    // Like the horse: the first free spot from the creature's feet up to just above its back
    private @Nullable Vec3d safeDismountPosition(E entity, Vec3d offset, LivingEntity passenger) {
        World world = entity.getEntityWorld();
        double x = entity.getX() + offset.x;
        double y = entity.getBoundingBox().minY;
        double z = entity.getZ() + offset.z;
        BlockPos.Mutable mutable = new BlockPos.Mutable();
        for (EntityPose pose : passenger.getPoses()) {
            mutable.set(x, y, z);
            double top = entity.getBoundingBox().maxY + 0.75;
            do {
                double height = world.getDismountHeight(mutable);
                if (mutable.getY() + height > top) break;
                if (Dismounting.canDismountInBlock(height)) {
                    Box box = passenger.getBoundingBox(pose);
                    Vec3d spot = new Vec3d(x, mutable.getY() + height, z);
                    if (Dismounting.canPlaceEntityAt(world, passenger, box.offset(spot))) {
                        passenger.setPose(pose);
                        return spot;
                    }
                }
                mutable.move(Direction.UP);
            } while (mutable.getY() < top);
        }
        return null;
    }

    @Override
    public void tickControlled(E entity, PlayerEntity rider, Vec3d input) {
        if (this.controllingPassenger(entity) != rider) return;
        // Turn with the rider (like a horse)
        entity.setYaw(rider.getYaw());
        entity.setPitch(rider.getPitch() * 0.5F);
        entity.lastYaw = entity.bodyYaw = entity.headYaw = entity.getYaw();

        if (!entity.isLogicalSideForUpdatingMovement()) return;
        boolean jumpAllowed = traits(entity).allowsMountJump();
        if (this.config.jump == Jump.CHARGED) {
            if (entity.isOnGround()) {
                if (this.pendingJump > 0.0F && jumpAllowed) {
                    this.jump(entity, this.pendingJump, input, true);
                }
                this.pendingJump = 0.0F;
            }
        } else if (this.config.jump == Jump.SIMPLE && jumpAllowed && entity.isOnGround() && rider.isJumping()) {
            this.jump(entity, SIMPLE_JUMP_STRENGTH, input, false);
        }
    }

    private void jump(E entity, float strength, Vec3d input, boolean forwardBoost) {
        double up = entity.getAttributeValue(EntityAttributes.JUMP_STRENGTH) * strength + entity.getJumpBoostVelocityModifier();
        Vec3d velocity = entity.getVelocity();
        entity.setVelocity(velocity.x, up, velocity.z);
        if (forwardBoost && input.z > 0.0) {
            float sin = MathHelper.sin(entity.getYaw() * MathHelper.RADIANS_PER_DEGREE);
            float cos = MathHelper.cos(entity.getYaw() * MathHelper.RADIANS_PER_DEGREE);
            entity.setVelocity(entity.getVelocity().add(-CHARGED_FORWARD_BOOST * sin * strength, 0.0,
                    CHARGED_FORWARD_BOOST * cos * strength));
        }
        entity.velocityDirty = true;
    }

    @Override
    public @Nullable Vec3d controlledMovementInput(E entity, PlayerEntity rider, Vec3d input) {
        if (this.controllingPassenger(entity) != rider) return null;
        if (this.config.autoForward) {
            return new Vec3d(0.0, 0.0, 1.0);
        }
        // Horse style: sideways at half speed, backwards at a quarter
        float sideways = rider.sidewaysSpeed * 0.5F;
        float forward = rider.forwardSpeed;
        if (forward <= 0.0F) {
            forward *= 0.25F;
        }
        return new Vec3d(sideways, 0.0, forward);
    }

    @Override
    public @Nullable Float riddenSpeed(E entity, PlayerEntity rider) {
        if (this.controllingPassenger(entity) != rider) return null;
        return (float) (entity.getAttributeValue(EntityAttributes.MOVEMENT_SPEED) * this.config.speedMultiplier);
    }

    @Override
    public boolean providesMountJump(E entity) {
        return this.config.jump == Jump.CHARGED && this.controllingPassenger(entity) != null;
    }

    @Override
    public void onMountJump(E entity, int strength) {
        if (this.config.jump != Jump.CHARGED) return;
        if (entity.getEntityWorld().isClient()) {
            // Same curve as the horse (JumpingMount.clampJumpStrength)
            this.pendingJump = strength >= 90 ? 1.0F : 0.4F + 0.4F * strength / 90.0F;
        } else if (this.config.jumpSound != null) {
            entity.playSound(this.config.jumpSound, 0.4F, 1.0F);
        }
    }

    @Override
    public @Nullable Boolean canUseSlot(E entity, EquipmentSlot slot) {
        if (slot != EquipmentSlot.SADDLE) return null;
        return this.config.saddle != null && entity.isAlive() && !entity.isBaby() && traits(entity).allowsSaddling();
    }

    @Override
    public @Nullable Boolean canDispenserEquip(E entity, EquipmentSlot slot) {
        return slot == EquipmentSlot.SADDLE && this.config.saddle != null ? Boolean.TRUE : null;
    }

    @Override
    public @Nullable Boolean canRemoveSaddle(E entity, PlayerEntity player) {
        return !entity.hasPassengers() && this.config.rule.test(entity, player);
    }

    // Fixed seats: who sat where, so riders saved with it (and players logging back in) get their seat back
    @Override
    public void write(E entity, WriteView view) {
        if (!this.config.seats.isFixed()) return;
        for (int i = 0; i < this.occupants.length; i++) {
            for (Entity passenger : entity.getPassengerList()) {
                if (passenger.getId() == this.occupants[i]) {
                    view.putString(SEAT_KEY_PREFIX + i, passenger.getUuidAsString());
                }
            }
        }
    }

    @Override
    public void read(E entity, ReadView view) {
        if (!this.config.seats.isFixed()) return;
        this.rememberedSeats.clear();
        for (int i = 0; i < this.occupants.length; i++) {
            final int seat = i;
            view.getOptionalString(SEAT_KEY_PREFIX + i).ifPresent(uuid -> {
                try {
                    this.rememberedSeats.put(UUID.fromString(uuid), seat);
                } catch (IllegalArgumentException ignored) {
                    // broken save entry: that rider just takes a free seat
                }
            });
        }
    }
    //endregion
}
