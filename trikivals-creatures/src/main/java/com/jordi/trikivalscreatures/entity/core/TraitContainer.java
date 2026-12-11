package com.jordi.trikivalscreatures.entity.core;

import com.jordi.trikivalscreatures.entity.core.trait.despawn.DespawnTrait;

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

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.function.Function;

/**
 * Holds the traits of one entity and fans out every hook to them, in builder order.
 * <p>
 * Hooks that vanilla calls every tick (or several times per tick) only go to the traits that actually override
 * them: those lists are worked out once, when the creature is created. Most traits implement two or three hooks,
 * so this skips most calls (the benchmark of 2026-12-03 showed ~4% of server time spent asking ten traits a
 * question none of them answered). Rare hooks (interact, save, ...) still go through every trait.
 */
public final class TraitContainer<E extends MobEntity> {
    private final E entity;
    private final List<CreatureTrait<E>> traits;

    // Traits that override each hot hook (empty = nobody: the hook costs nothing)
    private final CreatureTrait<E>[] tickers;
    private final CreatureTrait<E>[] beforeBaseTickers;
    private final CreatureTrait<E>[] afterBaseTickers;
    private final CreatureTrait<E>[] beforeMovers;
    private final CreatureTrait<E>[] travellers;
    private final CreatureTrait<E>[] afterTravellers;
    private final CreatureTrait<E>[] climbers;
    private final CreatureTrait<E>[] controllers;
    private final CreatureTrait<E>[] despawnGuards;
    private final CreatureTrait<E>[] effectFilters;
    private final CreatureTrait<E>[] scalers;
    // True when the definition has a DespawnTrait: the creature despawns like a regular mob (see DespawnTrait)
    private final boolean hasDespawnRules;

    private TraitContainer(E entity, List<CreatureTrait<E>> traits) {
        this.entity = entity;
        this.traits = traits;
        this.tickers = this.implementing("tick");
        this.beforeBaseTickers = this.implementing("beforeBaseTick");
        this.afterBaseTickers = this.implementing("afterBaseTick");
        this.beforeMovers = this.implementing("beforeTickMovement");
        this.travellers = this.implementing("travel");
        this.afterTravellers = this.implementing("afterTravel");
        this.climbers = this.implementing("isClimbing");
        this.controllers = this.implementing("controllingPassenger");
        this.despawnGuards = this.implementing("preventsDespawn");
        this.effectFilters = this.implementing("canHaveEffect");
        this.scalers = this.implementing("scaleFactor");
        this.hasDespawnRules = this.has(DespawnTrait.class);
    }

    // Names of the CreatureTrait hooks a trait class overrides, worked out once per trait class
    private static final ClassValue<Set<String>> OVERRIDDEN_HOOKS = new ClassValue<>() {
        @Override
        protected Set<String> computeValue(Class<?> type) {
            Set<String> names = new HashSet<>();
            for (Method method : type.getMethods()) {
                Class<?> declaredIn = method.getDeclaringClass();
                if (declaredIn != CreatureTrait.class && declaredIn != Object.class) names.add(method.getName());
            }
            return Set.copyOf(names);
        }
    };

    // The traits (in builder order) whose class overrides the given hook
    @SuppressWarnings("unchecked")
    private CreatureTrait<E>[] implementing(String hook) {
        List<CreatureTrait<E>> found = new ArrayList<>();
        for (CreatureTrait<E> t : this.traits) {
            if (OVERRIDDEN_HOOKS.get(t.getClass()).contains(hook)) found.add(t);
        }
        return found.toArray(new CreatureTrait[0]);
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
    // Creatures look traits up by class every tick (variant, moisture, ...), so each lookup is remembered per
    // creature: the first one scans the traits, later ones are a single map hit with no allocation.
    // NONE marks "this creature has no such trait".
    private static final Object NONE = new Object();
    private final Map<Class<?>, Object> lookups = new IdentityHashMap<>();

    private @Nullable Object lookup(Class<?> type) {
        Object cached = this.lookups.get(type);
        if (cached == null) {
            cached = NONE;
            for (CreatureTrait<E> trait : this.traits) {
                if (type.isInstance(trait)) {
                    cached = trait;
                    break;
                }
            }
            this.lookups.put(type, cached);
        }
        return cached == NONE ? null : cached;
    }

    public <T> Optional<T> find(Class<T> type) {
        return Optional.ofNullable(type.cast(this.lookup(type)));
    }

    public <T> T get(Class<T> type) {
        Object trait = this.lookup(type);
        if (trait == null) {
            throw new IllegalStateException(this.entity.getClass().getSimpleName() + " has no "
                    + type.getSimpleName() + ". Add it to the creature definition.");
        }
        return type.cast(trait);
    }

    public boolean has(Class<?> type) {
        return this.lookup(type) != null;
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
        for (CreatureTrait<E> t : this.tickers) t.tick(this.entity);
    }

    public void beforeBaseTick() {
        for (CreatureTrait<E> t : this.beforeBaseTickers) t.beforeBaseTick(this.entity);
    }

    public void afterBaseTick() {
        for (CreatureTrait<E> t : this.afterBaseTickers) t.afterBaseTick(this.entity);
    }

    public void beforeTickMovement() {
        for (CreatureTrait<E> t : this.beforeMovers) t.beforeTickMovement(this.entity);
    }

    /** True if a trait handled the movement. */
    public boolean travel(Vec3d movementInput) {
        for (CreatureTrait<E> t : this.travellers) {
            if (t.travel(this.entity, movementInput)) return true;
        }
        return false;
    }

    public void afterTravel(Vec3d movementInput) {
        for (CreatureTrait<E> t : this.afterTravellers) t.afterTravel(this.entity, movementInput);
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
        for (CreatureTrait<E> t : this.climbers) {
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
        for (CreatureTrait<E> t : this.controllers) {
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

    /** True if the creature has a DespawnTrait (its own despawn rules); false = vanilla rules of its base class. */
    public boolean hasDespawnRules() {
        return this.hasDespawnRules;
    }

    // Asked at least twice per tick for every mob (despawn check, mob cap count). Usually no trait answers
    // (no DespawnTrait = vanilla), one for a DespawnTrait or a creature let out of a bucket
    public boolean preventsDespawn() {
        for (CreatureTrait<E> t : this.despawnGuards) {
            if (t.preventsDespawn(this.entity)) return true;
        }
        return false;
    }

    public boolean canHaveEffect(StatusEffectInstance effect) {
        for (CreatureTrait<E> t : this.effectFilters) {
            if (!t.canHaveEffect(this.entity, effect)) return false;
        }
        return true;
    }

    public @Nullable Float scaleFactor() {
        for (CreatureTrait<E> t : this.scalers) {
            Float f = t.scaleFactor(this.entity);
            if (f != null) return f;
        }
        return null;
    }
    //endregion
}
