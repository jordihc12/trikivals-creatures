package com.jordi.trikivalscreatures.entity.core.base;

import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.CreatureRegistry;
import com.jordi.trikivalscreatures.entity.core.SoundSet;
import com.jordi.trikivalscreatures.entity.core.TraitContainer;
import com.jordi.trikivalscreatures.entity.core.anim.AnimationManager;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityDimensions;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.EquipmentSlot;
import net.minecraft.entity.JumpingMount;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.RideableInventory;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.pathing.EntityNavigation;
import net.minecraft.entity.damage.DamageSource;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.passive.TameableEntity;
import com.jordi.trikivalscreatures.entity.core.trait.SittableTrait;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.storage.ReadView;
import net.minecraft.storage.WriteView;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * Base for creatures that can be tamed (sit, follow their owner, ...).
 * Every override only forwards the vanilla hook to the definition or the traits, so the
 * creature class itself only holds what is truly unique to it.
 * <p>
 * Riding (generic, pig / camel style) is forwarded to the traits too: see MountTrait.
 * <p>
 * Keep in sync with {@link ModAnimalCreature} (same forwarding, different vanilla parent).
 */
public abstract class ModTameableCreature extends TameableEntity implements CreatureHost, JumpingMount, RideableInventory {
    // NO initializer on purpose: vanilla calls our hooks from its constructor, before subclass
    // fields are assigned. An initializer here would run afterwards and wipe the container.
    private TraitContainer<?> traits;

    protected ModTameableCreature(EntityType<? extends TameableEntity> type, World world) {
        super(type, world);
    }

    //region FRAMEWORK
    @Override
    public final CreatureDefinition<?> getDefinition() {
        return CreatureRegistry.definitionOf(this.getType());
    }

    @Override
    public final TraitContainer<?> traits() {
        if (this.traits == null) {
            this.traits = TraitContainer.create(this.getDefinition(), this);
        }
        return this.traits;
    }

    /** Override to return the creature's animation manager (ticked on the client). */
    public @Nullable AnimationManager<?, ?> getAnimationManager() {
        return null;
    }
    //endregion

    //region INITIALIZATION
    @Override
    protected void initDataTracker(DataTracker.Builder builder) {
        super.initDataTracker(builder);
        this.getDefinition().initDataTracker(builder);
    }

    @Override
    protected EntityNavigation createNavigation(World world) {
        EntityNavigation navigation = this.getDefinition().createNavigation(this, world);
        return navigation != null ? navigation : super.createNavigation(world);
    }

    @Override
    protected void initGoals() {
        this.getDefinition().applyBehaviours(this);
    }

    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason,
                                 @Nullable EntityData entityData) {
        EntityData data = super.initialize(world, difficulty, spawnReason, entityData);
        this.traits().onInitialize(world, spawnReason);
        return data;
    }
    //endregion

    //region SAVE / LOAD
    @Override
    protected void writeCustomData(WriteView view) {
        super.writeCustomData(view);
        this.traits().write(view);
    }

    @Override
    protected void readCustomData(ReadView view) {
        super.readCustomData(view);
        this.traits().read(view);
    }
    //endregion

    //region UPDATE
    @Override
    public void tick() {
        super.tick();
        if (this.getEntityWorld().isClient()) {
            AnimationManager<?, ?> animations = this.getAnimationManager();
            if (animations != null) {
                animations.tick();
            }
        }
        this.traits().tick();
    }

    @Override
    public void baseTick() {
        this.traits().beforeBaseTick();
        super.baseTick();
        this.traits().afterBaseTick();
    }

    @Override
    public void tickMovement() {
        this.traits().beforeTickMovement();
        super.tickMovement();
    }

    @Override
    public void travel(Vec3d movementInput) {
        if (!this.traits().travel(movementInput)) {
            super.travel(movementInput);
            this.traits().afterTravel(movementInput);
        }
    }

    @Override
    public boolean isClimbing() {
        return this.traits().isClimbing() || super.isClimbing();
    }

    @Override
    public boolean damage(ServerWorld world, DamageSource source, float amount) {
        boolean damaged = super.damage(world, source, amount);
        if (damaged && this.isAlive()) {
            this.traits().onDamaged(world, source, amount);
        }
        return damaged;
    }

    // A trait can turn a hit into something else (StorageMountTrait: sneak + left click removes the storage)
    @Override
    public boolean handleAttack(Entity attacker) {
        return this.traits().handleAttack(attacker) || super.handleAttack(attacker);
    }

    @Override
    protected void dropInventory(ServerWorld world) {
        super.dropInventory(world);
        this.traits().dropInventory(world);
    }

    @Override
    public boolean tryAttack(ServerWorld world, Entity target) {
        boolean hit = super.tryAttack(world, target);
        if (hit) {
            this.traits().onAttackHit(world, target);
        }
        return hit;
    }

    @Override
    public ActionResult interactMob(PlayerEntity player, Hand hand) {
        return this.traits().interact(player, hand).orElseGet(() -> super.interactMob(player, hand));
    }

    @Override
    public boolean canHaveStatusEffect(StatusEffectInstance effect) {
        return this.traits().canHaveEffect(effect) && super.canHaveStatusEffect(effect);
    }

    @Override
    public float getScaleFactor() {
        Float scale = this.traits().scaleFactor();
        return scale != null ? scale : super.getScaleFactor();
    }

    @Override
    public boolean cannotDespawn() {
        return super.cannotDespawn() || this.traits().preventsDespawn();
    }

    // Despawn rules: without a DespawnTrait, vanilla's for this base (an AnimalEntity never despawns by distance,
    // like cows). With one, the creature despawns like a regular mob (by distance to players, ranges from its spawn
    // group) when the trait's conditions allow it. Conditions and keepers (DespawnTrait, BucketableTrait) are
    // checked through preventsDespawn() in cannotDespawn()
    @Override
    public boolean canImmediatelyDespawn(double distanceSquared) {
        if (this.traits().preventsDespawn()) return false;
        return this.traits().hasDespawnRules() || super.canImmediatelyDespawn(distanceSquared);
    }
    //endregion

    //region RIDING
    // Generic vanilla riding (pig / camel style), all of it decided by traits (MountTrait). Without such a
    // trait every override falls back to vanilla, so the creature can't be ridden.
    @Override
    public @Nullable LivingEntity getControllingPassenger() {
        LivingEntity controller = this.traits().controllingPassenger();
        return controller != null ? controller : super.getControllingPassenger();
    }

    @Override
    protected void tickControlled(PlayerEntity controllingPlayer, Vec3d movementInput) {
        super.tickControlled(controllingPlayer, movementInput);
        this.traits().tickControlled(controllingPlayer, movementInput);
    }

    @Override
    protected Vec3d getControlledMovementInput(PlayerEntity controllingPlayer, Vec3d movementInput) {
        Vec3d input = this.traits().controlledMovementInput(controllingPlayer, movementInput);
        return input != null ? input : super.getControlledMovementInput(controllingPlayer, movementInput);
    }

    @Override
    protected float getSaddledSpeed(PlayerEntity controllingPlayer) {
        Float speed = this.traits().riddenSpeed(controllingPlayer);
        return speed != null ? speed : super.getSaddledSpeed(controllingPlayer);
    }

    // Horse jump bar (JumpingMount): only shown when a trait gives one and no trait blocks it (e.g. flying)
    @Override
    public boolean canJump() {
        return this.traits().providesMountJump() && this.traits().allowsMountJump();
    }

    // Client (rider): strength 0 is a too-short tap that the server never receives, so it is ignored
    @Override
    public void setJumpStrength(int strength) {
        if (strength > 0 && !this.traits().onRiderJump(strength)) {
            this.traits().onMountJump(strength);
        }
    }

    // Server
    @Override
    public void startJumping(int height) {
        if (height > 0 && !this.traits().onRiderJump(height)) {
            this.traits().onMountJump(height);
        }
    }

    @Override
    public void stopJumping() {
    }

    @Override
    protected boolean canAddPassenger(Entity passenger) {
        Boolean allowed = this.traits().canAddPassenger(passenger);
        return allowed != null ? allowed : super.canAddPassenger(passenger);
    }

    @Override
    protected void addPassenger(Entity passenger) {
        super.addPassenger(passenger);
        this.traits().onPassengerAdded(passenger);
    }

    @Override
    protected void removePassenger(Entity passenger) {
        super.removePassenger(passenger);
        this.traits().onPassengerRemoved(passenger);
    }

    @Override
    protected Vec3d getPassengerAttachmentPos(Entity passenger, EntityDimensions dimensions, float scaleFactor) {
        Vec3d seat = this.traits().passengerAttachment(passenger, dimensions, scaleFactor);
        return seat != null ? seat : super.getPassengerAttachmentPos(passenger, dimensions, scaleFactor);
    }

    @Override
    protected void updatePassengerPosition(Entity passenger, Entity.PositionUpdater positionUpdater) {
        super.updatePassengerPosition(passenger, positionUpdater);
        this.traits().afterPassengerMoved(passenger);
    }

    @Override
    public Vec3d updatePassengerForDismount(LivingEntity passenger) {
        Vec3d position = this.traits().dismountPosition(passenger);
        return position != null ? position : super.updatePassengerForDismount(passenger);
    }

    @Override
    public boolean canUseSlot(EquipmentSlot slot) {
        Boolean allowed = this.traits().canUseSlot(slot);
        return allowed != null ? allowed : super.canUseSlot(slot);
    }

    @Override
    protected boolean canDispenserEquipSlot(EquipmentSlot slot) {
        Boolean allowed = this.traits().canDispenserEquip(slot);
        return allowed != null ? allowed : super.canDispenserEquipSlot(slot);
    }

    @Override
    protected boolean canRemoveSaddle(PlayerEntity player) {
        Boolean allowed = this.traits().canRemoveSaddle(player);
        return allowed != null ? allowed : super.canRemoveSaddle(player);
    }

    // Inventory key (E) while riding: a trait's storage (StorageMountTrait). The client only sends it when a trait
    // says it has one (see ClientPlayerInteractionManagerMixin), otherwise E opens the player's inventory
    @Override
    public void openInventory(PlayerEntity player) {
        this.traits().openRidingInventory(player);
    }

    @Override
    public ActionResult interactAt(PlayerEntity player, Vec3d hitPos, Hand hand) {
        return this.traits().interactAt(player, hitPos, hand).orElseGet(() -> super.interactAt(player, hitPos, hand));
    }
    //endregion

    //region BREEDING
    // Breeding is done by BreedableTrait (love mode, mating, babies, eggs). The vanilla way into
    // love mode is switched off so feeding a creature can never trigger both systems at once.
    @Override
    public boolean isBreedingItem(ItemStack stack) {
        return false;
    }

    @Override
    public void lovePlayer(@Nullable PlayerEntity player) {
    }

    /** Used by BreedableTrait for babies of the same type. Runs the onChildCreated hooks. */
    @Override
    public @Nullable PassiveEntity createChild(ServerWorld world, PassiveEntity mate) {
        Entity created = this.getType().create(world, SpawnReason.BREEDING);
        if (created instanceof ModTameableCreature child) {
            this.traits().onChildCreated(mate, child);
            return child;
        }
        return null;
    }

    /** Keeps the SittableTrait (synced to the client for the animations) in step with vanilla. */
    @Override
    public void setSitting(boolean sitting) {
        super.setSitting(sitting);
        this.traits().find(SittableTrait.class).ifPresent(trait -> trait.sync(sitting));
    }

    @Override
    protected void onGrowUp() {
        super.onGrowUp();
        this.traits().onGrowUp();
    }
    //endregion

    //region SOUNDS
    @Override
    protected @Nullable SoundEvent getAmbientSound() {
        SoundSet<?> sounds = this.getDefinition().sounds();
        return sounds != null && sounds.hasAmbient() ? sounds.ambient(this) : super.getAmbientSound();
    }

    @Override
    protected @Nullable SoundEvent getHurtSound(DamageSource source) {
        SoundSet<?> sounds = this.getDefinition().sounds();
        return sounds != null && sounds.hasHurt() ? sounds.hurt(this) : super.getHurtSound(source);
    }

    @Override
    protected @Nullable SoundEvent getDeathSound() {
        SoundSet<?> sounds = this.getDefinition().sounds();
        return sounds != null && sounds.hasDeath() ? sounds.death(this) : super.getDeathSound();
    }

    @Override
    protected SoundEvent getSwimSound() {
        SoundSet<?> sounds = this.getDefinition().sounds();
        SoundEvent swim = sounds != null && sounds.hasSwim() ? sounds.swim(this) : null;
        return swim != null ? swim : super.getSwimSound();
    }

    /** Plays the attack sound of the SoundSet, if it has one. */
    public void playAttackSound() {
        SoundSet<?> sounds = this.getDefinition().sounds();
        SoundEvent attack = sounds != null ? sounds.attack(this) : null;
        if (attack != null) {
            this.playSound(attack, 1.0F, (this.random.nextFloat() - this.random.nextFloat()) * 0.2F + 1.0F);
        }
    }
    //endregion
}
