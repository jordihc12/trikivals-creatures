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

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.function.Function;

/**
 * Holds the traits of one entity and fans out every hook to them, in builder order.
 */
public final class TraitContainer<E extends MobEntity> {
    private final E entity;
    private final List<CreatureTrait<E>> traits;

    private TraitContainer(E entity, List<CreatureTrait<E>> traits) {
        this.entity = entity;
        this.traits = traits;
    }

    @SuppressWarnings("unchecked")
    public static <E extends MobEntity> TraitContainer<E> create(CreatureDefinition<E> definition, MobEntity entity) {
        E typed = (E) entity;
        List<CreatureTrait<E>> list = new ArrayList<>();
        for (TraitSpec<E> spec : definition.traitSpecs()) {
            list.add(spec.create(typed));
        }
        return new TraitContainer<>(typed, List.copyOf(list));
    }

    //region LOOKUP
    public <T> Optional<T> find(Class<T> type) {
        for (CreatureTrait<E> trait : this.traits) {
            if (type.isInstance(trait)) {
                return Optional.of(type.cast(trait));
            }
        }
        return Optional.empty();
    }

    public <T> T get(Class<T> type) {
        return this.find(type).orElseThrow(() -> new IllegalStateException(
                this.entity.getClass().getSimpleName() + " has no " + type.getSimpleName()
                        + ". Add it to the creature definition."));
    }

    public boolean has(Class<?> type) {
        return this.find(type).isPresent();
    }
    //endregion

    //region HOOKS
    public void validate() {
        for (CreatureTrait<E> t : this.traits) t.validate(this.entity);
    }

    public void onInitialize(ServerWorldAccess world, SpawnReason reason) {
        for (CreatureTrait<E> t : this.traits) t.onInitialize(this.entity, world, reason);
    }

    public void tick() {
        for (CreatureTrait<E> t : this.traits) t.tick(this.entity);
    }

    public void beforeBaseTick() {
        for (CreatureTrait<E> t : this.traits) t.beforeBaseTick(this.entity);
    }

    public void afterBaseTick() {
        for (CreatureTrait<E> t : this.traits) t.afterBaseTick(this.entity);
    }

    public void beforeTickMovement() {
        for (CreatureTrait<E> t : this.traits) t.beforeTickMovement(this.entity);
    }

    /** True if a trait handled the movement. */
    public boolean travel(Vec3d movementInput) {
        for (CreatureTrait<E> t : this.traits) {
            if (t.travel(this.entity, movementInput)) return true;
        }
        return false;
    }

    public void afterTravel(Vec3d movementInput) {
        for (CreatureTrait<E> t : this.traits) t.afterTravel(this.entity, movementInput);
    }

    /** True if a trait used the jump. */
    public boolean onRiderJump(int strength) {
        for (CreatureTrait<E> t : this.traits) {
            if (t.onRiderJump(this.entity, strength)) return true;
        }
        return false;
    }

    public boolean allowsMountJump() {
        for (CreatureTrait<E> t : this.traits) {
            if (!t.allowsMountJump(this.entity)) return false;
        }
        return true;
    }

    /** True if a trait used the key. */
    public boolean onRiderKey(PlayerEntity rider, RiderKey key) {
        for (CreatureTrait<E> t : this.traits) {
            if (t.onRiderKey(this.entity, rider, key)) return true;
        }
        return false;
    }

    public boolean isClimbing() {
        for (CreatureTrait<E> t : this.traits) {
            if (t.isClimbing(this.entity)) return true;
        }
        return false;
    }

    /** True if a trait cancelled the hit. */
    public boolean handleAttack(Entity attacker) {
        for (CreatureTrait<E> t : this.traits) {
            if (t.handleAttack(this.entity, attacker)) return true;
        }
        return false;
    }

    public void dropInventory(ServerWorld world) {
        for (CreatureTrait<E> t : this.traits) t.dropInventory(this.entity, world);
    }

    public void onDamaged(ServerWorld world, DamageSource source, float amount) {
        for (CreatureTrait<E> t : this.traits) t.onDamaged(this.entity, world, source, amount);
    }

    public void onAttackHit(ServerWorld world, Entity target) {
        for (CreatureTrait<E> t : this.traits) t.onAttackHit(this.entity, world, target);
    }

    //region RIDING
    // First trait with an opinion (non-null) wins
    private <T> @Nullable T first(Function<CreatureTrait<E>, @Nullable T> hook) {
        for (CreatureTrait<E> t : this.traits) {
            T value = hook.apply(t);
            if (value != null) return value;
        }
        return null;
    }

    // Vanilla asks this many times per tick for every creature, ridden or not, so it is kept cheap: nobody on
    // board means no controller (no trait is asked), and a plain loop instead of first() so no lambda is created
    public @Nullable LivingEntity controllingPassenger() {
        if (!this.entity.hasPassengers()) return null;
        for (CreatureTrait<E> t : this.traits) {
            LivingEntity controller = t.controllingPassenger(this.entity);
            if (controller != null) return controller;
        }
        return null;
    }

    public void tickControlled(PlayerEntity rider, Vec3d input) {
        for (CreatureTrait<E> t : this.traits) t.tickControlled(this.entity, rider, input);
    }

    public @Nullable Vec3d controlledMovementInput(PlayerEntity rider, Vec3d input) {
        return this.first(t -> t.controlledMovementInput(this.entity, rider, input));
    }

    public @Nullable Float riddenSpeed(PlayerEntity rider) {
        return this.first(t -> t.riddenSpeed(this.entity, rider));
    }

    public boolean providesMountJump() {
        for (CreatureTrait<E> t : this.traits) {
            if (t.providesMountJump(this.entity)) return true;
        }
        return false;
    }

    public void onMountJump(int strength) {
        for (CreatureTrait<E> t : this.traits) t.onMountJump(this.entity, strength);
    }

    public @Nullable Boolean canAddPassenger(Entity passenger) {
        return this.first(t -> t.canAddPassenger(this.entity, passenger));
    }

    public void onPassengerAdded(Entity passenger) {
        for (CreatureTrait<E> t : this.traits) t.onPassengerAdded(this.entity, passenger);
    }

    public void onPassengerRemoved(Entity passenger) {
        for (CreatureTrait<E> t : this.traits) t.onPassengerRemoved(this.entity, passenger);
    }

    public @Nullable Vec3d passengerAttachment(Entity passenger, EntityDimensions dimensions, float scale) {
        return this.first(t -> t.passengerAttachment(this.entity, passenger, dimensions, scale));
    }

    public void afterPassengerMoved(Entity passenger) {
        for (CreatureTrait<E> t : this.traits) t.afterPassengerMoved(this.entity, passenger);
    }

    public @Nullable Vec3d dismountPosition(LivingEntity passenger) {
        return this.first(t -> t.dismountPosition(this.entity, passenger));
    }

    public @Nullable Boolean canUseSlot(EquipmentSlot slot) {
        return this.first(t -> t.canUseSlot(this.entity, slot));
    }

    public @Nullable Boolean canDispenserEquip(EquipmentSlot slot) {
        return this.first(t -> t.canDispenserEquip(this.entity, slot));
    }

    public boolean allowsRiderControl(PlayerEntity rider) {
        for (CreatureTrait<E> t : this.traits) {
            if (!t.allowsRiderControl(this.entity, rider)) return false;
        }
        return true;
    }

    public boolean allowsSaddling() {
        for (CreatureTrait<E> t : this.traits) {
            if (!t.allowsSaddling(this.entity)) return false;
        }
        return true;
    }

    public boolean hasRidingInventory() {
        for (CreatureTrait<E> t : this.traits) {
            if (t.hasRidingInventory(this.entity)) return true;
        }
        return false;
    }

    public boolean openRidingInventory(PlayerEntity player) {
        for (CreatureTrait<E> t : this.traits) {
            if (t.openRidingInventory(this.entity, player)) return true;
        }
        return false;
    }

    public @Nullable Boolean canRemoveSaddle(PlayerEntity player) {
        return this.first(t -> t.canRemoveSaddle(this.entity, player));
    }

    public Optional<ActionResult> interactAt(PlayerEntity player, Vec3d hitPos, Hand hand) {
        for (CreatureTrait<E> t : this.traits) {
            Optional<ActionResult> result = t.interactAt(this.entity, player, hitPos, hand);
            if (result.isPresent()) return result;
        }
        return Optional.empty();
    }
    //endregion

    public Optional<ActionResult> interact(PlayerEntity player, Hand hand) {
        for (CreatureTrait<E> t : this.traits) {
            Optional<ActionResult> result = t.interact(this.entity, player, hand);
            if (result.isPresent()) return result;
        }
        return Optional.empty();
    }

    public void write(WriteView view) {
        for (CreatureTrait<E> t : this.traits) t.write(this.entity, view);
    }

    public void read(ReadView view) {
        for (CreatureTrait<E> t : this.traits) t.read(this.entity, view);
        for (CreatureTrait<E> t : this.traits) t.afterLoad(this.entity);
    }

    public void writeToBucket(NbtCompound nbt) {
        for (CreatureTrait<E> t : this.traits) t.writeToBucket(this.entity, nbt);
    }

    public void readFromBucket(NbtCompound nbt) {
        for (CreatureTrait<E> t : this.traits) t.readFromBucket(this.entity, nbt);
    }

    @SuppressWarnings("unchecked")
    public void onChildCreated(@Nullable Entity mate, MobEntity child) {
        if (!this.entity.getClass().isInstance(child)) return;
        E typedChild = (E) child;
        E typedMate = this.entity.getClass().isInstance(mate) ? (E) mate : null;
        for (CreatureTrait<E> t : this.traits) t.onChildCreated(this.entity, typedMate, typedChild);
    }

    public void onGrowUp() {
        for (CreatureTrait<E> t : this.traits) t.onGrowUp(this.entity);
    }

    public boolean preventsDespawn() {
        for (CreatureTrait<E> t : this.traits) {
            if (t.preventsDespawn(this.entity)) return true;
        }
        return false;
    }

    public boolean canHaveEffect(StatusEffectInstance effect) {
        for (CreatureTrait<E> t : this.traits) {
            if (!t.canHaveEffect(this.entity, effect)) return false;
        }
        return true;
    }

    public @Nullable Float scaleFactor() {
        for (CreatureTrait<E> t : this.traits) {
            Float f = t.scaleFactor(this.entity);
            if (f != null) return f;
        }
        return null;
    }
    //endregion
}
