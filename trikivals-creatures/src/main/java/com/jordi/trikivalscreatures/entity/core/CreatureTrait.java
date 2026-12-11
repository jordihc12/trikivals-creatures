package com.jordi.trikivalscreatures.entity.core;

import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.nbt.NbtCompound;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.ServerWorldAccess;
import org.jetbrains.annotations.Nullable;

import java.util.Optional;

/**
 * A reusable piece of creature behaviour ("puzzle piece").
 * <p>
 * One instance is created per entity (by its {@link TraitSpec}), so a trait can keep state
 * (timers, sizes, ...). Every hook has an empty default: override only what the piece needs.
 * Hooks are called by the base classes in {@code entity.core.base}, in the order the traits
 * were added to the {@link CreatureDefinition} builder.
 * <p>
 * The hooks vanilla calls every tick are only called on traits whose class overrides them (see
 * {@link TraitContainer}), so an unused hook costs nothing. Override hooks in the trait class itself (or a parent
 * class), not through a lambda-built trait.
 */
public interface CreatureTrait<E extends MobEntity> {

    /**
     * Checks the creature is set up correctly (e.g. a trait that needs an AI goal or another trait).
     * Called once per entity, right after its goals were added (server only). Throw an
     * {@link IllegalStateException} with a clear message to report a mistake in the definition.
     */
    default void validate(E entity) {}

    /** Natural spawn / spawn egg / summon. Called after the vanilla initialize (server only). */
    default void onInitialize(E entity, ServerWorldAccess world, SpawnReason reason) {}

    /** Every tick, both sides. Check {@code entity.getEntityWorld().isClient()} if needed. */
    default void tick(E entity) {}

    default void beforeBaseTick(E entity) {}

    default void afterBaseTick(E entity) {}

    /** Before the vanilla tickMovement (AI movement, jumping, ...). */
    default void beforeTickMovement(E entity) {}

    /** Custom movement. Return true when the trait handled it (vanilla travel is then skipped). */
    default boolean travel(E entity, Vec3d movementInput) { return false; }

    /**
     * After the vanilla movement of this tick (only when no trait handled {@link #travel}).
     * Good place to adjust the velocity vanilla just computed (e.g. climbing speed).
     * Runs on the side that moves the entity (server, or the client of a player riding it).
     */
    default void afterTravel(E entity, Vec3d movementInput) {}

    /** True makes vanilla treat the entity as climbing (like a spider on a wall or a mob on a ladder). */
    default boolean isClimbing(E entity) { return false; }

    /**
     * Something is about to hit it (before any damage, both sides). Return true to cancel the hit, e.g. when the
     * left click means something else (StorageMountTrait: sneak + left click removes the storage).
     */
    default boolean handleAttack(E entity, Entity attacker) { return false; }

    /** It died: drop what the trait holds (server). */
    default void dropInventory(E entity, ServerWorld world) {}

    /** The entity took damage and is still alive (server only). */
    default void onDamaged(E entity, ServerWorld world, DamageSource source, float amount) {}

    /** A melee attack of this entity hit its target (server only). */
    default void onAttackHit(E entity, ServerWorld world, Entity target) {}

    /**
     * The rider pressed jump (horse-like mounts: on release, strength 1-100). Return true to use it,
     * then the normal jump is skipped. Called on both sides (the rider's client and the server).
     */
    default boolean onRiderJump(E entity, int strength) { return false; }

    /** False stops horse-like mounts from charging and doing their own jump (e.g. while flying). */
    default boolean allowsMountJump(E entity) { return true; }

    /**
     * The rider pressed one of the mod's mount keys (see {@link RiderKey}). Return true if the trait used it.
     * Called on both sides (the rider's client first, then the server through a packet).
     */
    default boolean onRiderKey(E entity, PlayerEntity rider, RiderKey key) { return false; }

    //region RIDING
    // Forwarded by the creature bases (ModAnimalCreature, ModTameableCreature and so ModWaterAnimalCreature).
    // Used by MountTrait. For the "Nullable" hooks, null means "no opinion": the next trait, then vanilla, decides.

    /** Who steers the creature. Called often, on both sides: keep it cheap. */
    default @Nullable LivingEntity controllingPassenger(E entity) { return null; }

    /**
     * A player steers it: runs every tick before it moves (turn with the rider, start a jump...).
     * Runs on the side that moves it (the rider's client, see {@code isLogicalSideForUpdatingMovement}).
     * {@code input} is the movement input of {@link #controlledMovementInput}.
     */
    default void tickControlled(E entity, PlayerEntity rider, Vec3d input) {}

    /** Movement input while a player steers it (x = sideways, z = forward), from the rider's keys. */
    default @Nullable Vec3d controlledMovementInput(E entity, PlayerEntity rider, Vec3d input) { return null; }

    /** Movement speed while a player steers it (like the movement speed attribute). */
    default @Nullable Float riddenSpeed(E entity, PlayerEntity rider) { return null; }

    /** True gives the rider the horse jump bar (charged jump). The mount jump is then {@link #onMountJump}. */
    default boolean providesMountJump(E entity) { return false; }

    /**
     * The rider released a charged jump (strength 1-100), after no trait used it in {@link #onRiderJump}.
     * Client (rider): set up the jump. Server: sounds and the like.
     */
    default void onMountJump(E entity, int strength) {}

    /** Can this entity get on now (seats, rules)? Also used by commands. */
    default @Nullable Boolean canAddPassenger(E entity, Entity passenger) { return null; }

    /** Someone got on (both sides; the server decides first and syncs). */
    default void onPassengerAdded(E entity, Entity passenger) {}

    /** Someone got off (both sides). */
    default void onPassengerRemoved(E entity, Entity passenger) {}

    /**
     * Where a passenger sits, relative to the creature's position (already turned with the creature),
     * like the vanilla passenger attachment. {@code scale} is the creature's size factor.
     */
    default @Nullable Vec3d passengerAttachment(E entity, Entity passenger, EntityDimensions dimensions, float scale) { return null; }

    /** After a passenger was moved to its seat (every tick). */
    default void afterPassengerMoved(E entity, Entity passenger) {}

    /** Where a passenger ends up when getting off. */
    default @Nullable Vec3d dismountPosition(E entity, LivingEntity passenger) { return null; }

    /** Can the creature use that equipment slot (e.g. the saddle slot)? */
    default @Nullable Boolean canUseSlot(E entity, EquipmentSlot slot) { return null; }

    /** Can a dispenser put equipment in that slot (e.g. a saddle)? */
    default @Nullable Boolean canDispenserEquip(E entity, EquipmentSlot slot) { return null; }

    /** False stops this player from steering (e.g. BuckingTrait while untamed). Every trait must agree. */
    default boolean allowsRiderControl(E entity, PlayerEntity rider) { return true; }

    /** False stops the creature from being saddled right now (e.g. BuckingTrait while untamed). */
    default boolean allowsSaddling(E entity) { return true; }

    /**
     * Storage the rider opens with the inventory key (E), like a donkey's chest. True if this creature has one
     * right now (both sides: the client decides whether E opens it or the player's own inventory).
     */
    default boolean hasRidingInventory(E entity) { return false; }

    /** Opens that storage for the player (server). Return true if this trait opened it. */
    default boolean openRidingInventory(E entity, PlayerEntity player) { return false; }

    /** Can this player take the saddle off with shears? */
    default @Nullable Boolean canRemoveSaddle(E entity, PlayerEntity player) { return null; }

    /**
     * Right click with the exact spot hit, relative to the creature's position. Vanilla calls this just
     * before {@link #interact} (both sides). A present result stops the chain like {@link #interact}.
     */
    default Optional<ActionResult> interactAt(E entity, PlayerEntity player, Vec3d hitPos, Hand hand) { return Optional.empty(); }
    //endregion

    /** Right click by a player. A present result stops the chain (later traits and vanilla don't run). */
    default Optional<ActionResult> interact(E entity, PlayerEntity player, Hand hand) { return Optional.empty(); }

    default void write(E entity, WriteView view) {}

    default void read(E entity, ReadView view) {}

    /** After every trait has read its data (world load). Good place to re-apply derived state. */
    default void afterLoad(E entity) {}

    /** Data kept inside the bucket item (only for creatures with a BucketableTrait). */
    default void writeToBucket(E entity, NbtCompound nbt) {}

    default void readFromBucket(E entity, NbtCompound nbt) {}

    /**
     * A baby was made by breeding (born or put inside an egg). Use it to pass things on to the baby
     * (variant, size, ...). {@code mate} is null when the partner is not the same creature.
     * Note: BreedableTrait calls setBaby(true) on the child right after this.
     */
    default void onChildCreated(E parent, @Nullable E mate, E child) {}

    default void onGrowUp(E entity) {}

    /**
     * True keeps the entity from despawning (e.g. let out of a bucket). On top of vanilla's own rules, which always
     * apply. For a creature's despawn rules use {@code DespawnTrait} rather than overriding this in other traits.
     */
    default boolean preventsDespawn(E entity) { return false; }

    /** False makes the entity immune to that effect. */
    default boolean canHaveEffect(E entity, StatusEffectInstance effect) { return true; }

    /** Overrides the vanilla scale factor (babies are 0.5 by default). Null = no opinion. */
    default @Nullable Float scaleFactor(E entity) { return null; }
}
