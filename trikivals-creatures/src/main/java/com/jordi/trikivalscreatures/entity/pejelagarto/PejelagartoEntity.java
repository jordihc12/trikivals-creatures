package com.jordi.trikivalscreatures.entity.pejelagarto;

import com.jordi.trikivalscreatures.blocks.ModBlocks;
import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.SoundSet;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import com.jordi.trikivalscreatures.entity.core.base.ModTameableCreature;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviour;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviours;
import com.jordi.trikivalscreatures.entity.core.trait.EffectImmunityTrait;
import com.jordi.trikivalscreatures.entity.core.trait.EffectOnHitTrait;
import com.jordi.trikivalscreatures.entity.core.trait.MilkableTrait;
import com.jordi.trikivalscreatures.entity.core.trait.MoistureTrait;
import com.jordi.trikivalscreatures.entity.core.trait.RangedProjectileTrait;
import com.jordi.trikivalscreatures.entity.core.trait.SittableTrait;
import com.jordi.trikivalscreatures.entity.core.trait.TameWithItemTrait;
import com.jordi.trikivalscreatures.entity.core.trait.breeding.BreedableTrait;
import com.jordi.trikivalscreatures.entity.core.trait.breeding.BreedingCondition;
import com.jordi.trikivalscreatures.entity.core.trait.breeding.BreedingOutcome;
import com.jordi.trikivalscreatures.entity.core.trait.breeding.EggLayingTrait;
import com.jordi.trikivalscreatures.entity.core.trait.variants.VariantTrait;
import com.jordi.trikivalscreatures.entity.ModEntities;
import com.jordi.trikivalscreatures.entity.core.behaviour.goal.CustomMeleeAttackMob;
import com.jordi.trikivalscreatures.entity.core.behaviour.goal.CustomRangedAttackMob;
import com.jordi.trikivalscreatures.entity.core.anim.AnimationManager;
import com.jordi.trikivalscreatures.entity.core.anim.AnimationRules;
import com.jordi.trikivalscreatures.entity.core.anim.Motion;
import com.jordi.trikivalscreatures.entity.pejelagarto.ai.PejelagartoAttackGoal;
import com.jordi.trikivalscreatures.entity.pejelagarto.ai.PejelagartoMoveControl;
import com.jordi.trikivalscreatures.entity.pejelagarto.ai.PejelagartoWanderInWater;
import com.jordi.trikivalscreatures.entity.pejelagarto.anims.PejelagartoAnimation;
import com.jordi.trikivalscreatures.entity.pejelagarto.spit.PejelagartoSpitEntity;
import com.jordi.trikivalscreatures.sound.ModSounds;
import com.jordi.trikivalscreatures.utils.ModTags;
import net.minecraft.entity.EntityPose;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnLocationTypes;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.WanderAroundGoal;
import net.minecraft.entity.ai.pathing.AmphibiousSwimNavigation;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.effect.StatusEffectInstance;
import net.minecraft.entity.effect.StatusEffects;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.item.Items;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvent;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.MathHelper;
import net.minecraft.util.math.Vec3d;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;

import java.util.List;

public class PejelagartoEntity extends ModTameableCreature implements CustomRangedAttackMob, CustomMeleeAttackMob {

// SYNCED DATA (must be registered here, in the concrete class)
    public static final TrackedData<Integer> VARIANT =
            DataTracker.registerData(PejelagartoEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> ATTACKING =
            DataTracker.registerData(PejelagartoEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Boolean> SITTING =
            DataTracker.registerData(PejelagartoEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    private static final int POISON_ATTACK_DURATION = 100; // 100 / 20 = 5 sec

// ANIMATIONS (first matching rule wins)
    private static final AnimationRules<PejelagartoEntity, PejelagartoAnimation> ANIMATIONS =
            AnimationRules.<PejelagartoEntity, PejelagartoAnimation>builder()
                    .when(PejelagartoEntity::getIsSitting, PejelagartoAnimation.SIT)
                    .when(PejelagartoEntity::isAttacking, PejelagartoAnimation.ATTACK)
                    .when(Motion.falling(0.5), PejelagartoAnimation.FALL)
                    .when(Motion.movingHorizontally(0.01).and(Motion.inWater()), PejelagartoAnimation.SWIM)
                    .when(Motion.movingHorizontally(0.01), PejelagartoAnimation.WALK)
                    .when(Motion.inWater(), PejelagartoAnimation.IDLE_WATER)
                    .otherwise(PejelagartoAnimation.IDLE);

// DEFINITION: all the pieces of the Pejelagarto
    public static final CreatureDefinition<PejelagartoEntity> DEFINITION =
            CreatureDefinition.<PejelagartoEntity>builder("pejelagarto", PejelagartoEntity::new, SpawnGroup.CREATURE)
                    .dimensions(0.45f, 0.2f)
                    .attributes(() -> AnimalEntity.createMobAttributes()
                            .add(EntityAttributes.TEMPT_RANGE, 10.0F)
                            .add(EntityAttributes.MAX_HEALTH, 10.0F)
                            .add(EntityAttributes.MOVEMENT_SPEED, 0.2f)
                            .add(EntityAttributes.ATTACK_DAMAGE, 3f))
                    .navigation(AmphibiousSwimNavigation::new)
                    .tracked(ATTACKING, false)
                    .traits(loadTraits())
                    .behaviours(loadBehaviours())
                    .sounds(SoundSet.<PejelagartoEntity>builder()
                            .ambient(PejelagartoEntity::ambientSoundFor)
                            .hurt(PejelagartoEntity::hurtSoundFor)
                            .death(PejelagartoEntity::deathSoundFor)
                            .attack(PejelagartoEntity::attackSoundFor)
                            .build())
                    // Spawns on its blocks (see canSpawn), groups of 3-6 by default. Where and how often:
                    // data/trikivals-creatures/region_spawns/pejelagarto.json (by region / subregion)
                    .spawnRules(SpawnLocationTypes.ON_GROUND, PejelagartoEntity::canSpawn, 3, 6)
                    .build();

    /** Pieces (order matters for right click: bottle, sit, taming, then breeding). */
    private static List<TraitSpec<PejelagartoEntity>> loadTraits() {
        return List.of(
                // Variant by biome; its attribute changes (faster jungle, tougher sand) come from VariantData
                VariantTrait.<PejelagartoEntity, PejelagartoVariant>builder(VARIANT, PejelagartoVariant.VARIANTS)
                        .mutation(PejelagartoVariant.ALBINO, 200) // 1 / 200 babies are albino
                        .spec(),
                MoistureTrait.spec(600, 200), // 30 s to charge, dehydrated below 10 s
                // Tamed: right click with a glass bottle to get a splash potion of its poison
                MilkableTrait.<PejelagartoEntity>builder(PejelagartoEntity::poisonFor).spec(),
                SittableTrait.spec(SITTING),
                TameWithItemTrait.spec(stack -> stack.isOf(Items.RABBIT), 3),
                // Breeds with rabbit (once tamed, the taming trait above lets the rabbit through)
                // and lays 1 egg on sand. The egg keeps the baby (variant inherited from a parent)
                BreedableTrait.<PejelagartoEntity>builder(Items.RABBIT)
                        .condition(BreedingCondition.notSitting())
                        .outcome(BreedingOutcome.layEggs())
                        .spec(),
                EggLayingTrait.<PejelagartoEntity>builder(() -> ModBlocks.PEJELAGARTO_EGG)
                        .eggs(1, 1)
                        .giveUpAfter(6000, EggLayingTrait.GiveUp.DROP_EGGS) // no sand within 5 min: drops the egg
                        .spec(),
                // Bite: poison 1, plus the variant's poison level (pink: poison 2)
                EffectOnHitTrait.spec(pejelagarto -> new StatusEffectInstance(StatusEffects.POISON,
                        POISON_ATTACK_DURATION, pejelagarto.getVariant().poisonLevel())),
                EffectImmunityTrait.spec(StatusEffects.POISON),
                // Only albinos spit
                RangedProjectileTrait.<PejelagartoEntity>builder(
                                pejelagarto -> new PejelagartoSpitEntity(pejelagarto.getEntityWorld(), pejelagarto))
                        .sound(SoundEvents.ENTITY_LLAMA_SPIT)
                        .range(4, 40)
                        .when(pejelagarto -> pejelagarto.getVariant() == PejelagartoVariant.ALBINO)
                        .spec()
        );
    }

    /** AI, highest priority first. */
    private static List<Behaviour<PejelagartoEntity>> loadBehaviours() {
        return List.of(
                Behaviours.escapeDanger(2.0F, 10, 10),
                Behaviours.rangedAttack(1, 40, 20.0F),
                brain -> brain.addGoal(new PejelagartoAttackGoal(brain.entity(), 1, true)),
                Behaviours.breed(1.15),
                Behaviours.sit(),
                // After sit: a sitting Pejelagarto waits to lay its egg until it stands up
                Behaviours.layEggs(1.15),
                Behaviours.followOwner(1.0, 10.0F, 2.0F),
                Behaviours.tempt(1.15, stack -> stack.isOf(Items.RABBIT)),
                Behaviours.followParent(1.0f),
                // Wandering on land and going back to the water share the same priority
                brain -> brain.addGoals(
                        new WanderAroundGoal(brain.entity(), 1.0f),
                        new PejelagartoWanderInWater(brain.entity(), 1.0)),
                Behaviours.lookAtPlayers(1.0f),
                Behaviours.lookAround(),
                // Targets
                Behaviours.revenge(),
                Behaviours.territorial(20, 20)
        );
    }

    private final AnimationManager<PejelagartoEntity, PejelagartoAnimation> animationManager =
            new AnimationManager<>(this, PejelagartoAnimation.class, ANIMATIONS);

    public PejelagartoEntity(EntityType<? extends TameableEntity> entityType, World world) {
        super(entityType, world);
        this.setPathfindingPenalty(PathNodeType.WATER, 4.0F);
        this.moveControl = new PejelagartoMoveControl(this);
    }

//region UNIQUE RULES
    public static boolean canSpawn(EntityType<PejelagartoEntity> entity, WorldAccess world, SpawnReason spawnReason, BlockPos pos, Random random) {
        return world.getBlockState(pos.down()).isIn(ModTags.Blocks.PEJELAGARTO_SPAWNABLE_ON) && isLightLevelValidForNaturalSpawn(world, pos);
    }

    // Poison collected with a bottle: stronger for adults, plus the variant's poison level
    private static StatusEffectInstance poisonFor(PejelagartoEntity entity) {
        int level = entity.getVariant().poisonLevel();
        return entity.isBaby()
                ? new StatusEffectInstance(StatusEffects.POISON, 100, level)
                : new StatusEffectInstance(StatusEffects.POISON, 300, level + 1);
    }

    /** Baby hatched from an egg placed by hand (no saved baby inside): the egg's variant, with the mutation chance. */
    public static PejelagartoEntity createNewChild(ServerWorld world, Vec3d pos, PejelagartoVariant variant) {
        PejelagartoEntity baby = ModEntities.PEJELAGARTO.create(world, SpawnReason.BREEDING);
        if (baby != null) {
            baby.setBaby(true);
            baby.refreshPositionAndAngles(
                    pos.getX(),
                    pos.getY(),
                    pos.getZ(),
                    MathHelper.wrapDegrees(world.random.nextFloat() * 360.0F),
                    0.0F);
            baby.variants().assignWithMutation(variant);
        }
        return baby;
    }

    @Override
    protected void updateLimbs(float posDelta) {
        float f = (this.getPose() == EntityPose.STANDING) ? Math.min(posDelta * 6.0F, 1.0F) : 0;
        this.limbAnimator.updateLimbs(f, 0.2F, this.isBaby() ? 3.0F : 1.0F);
    }

    @Override
    public int getMeleeAttackRange() {
        return 2;
    }

    @Override
    public boolean canPerformMeleeAttack(LivingEntity target) {
        return this.getVariant() != PejelagartoVariant.PLAINS && target != null && !(target instanceof PejelagartoEntity);
    }

    // Only wild Pejelagartos of an attacking variant defend a territory. Plains ones never attack, and tamed ones
    // don't pick fights (they still fight back when hit). Others skip the territorial search entirely
    @Override
    public boolean canBeTerritorial() {
        return this.getVariant() != PejelagartoVariant.PLAINS && !this.isTamed();
    }
//endregion

//region SOUNDS
    private static SoundEvent ambientSoundFor(PejelagartoEntity entity) {
        if (ModSounds.checkEasterEggSound(entity)) {
            return ModSounds.EASTER_EGG_AMBIENT;
        }
        return switch (entity.getVariant()) {
            case PINK -> PejelagartoSounds.PEJELAGARTO_IDLE_SOUND_PINK;
            case ALBINO -> PejelagartoSounds.PEJELAGARTO_IDLE_SOUND_ALBINO;
            case PLAINS, JUNGLE, SAND -> PejelagartoSounds.PEJELAGARTO_IDLE_SOUND;
        };
    }

    private static SoundEvent hurtSoundFor(PejelagartoEntity entity) {
        return switch (entity.getVariant()) {
            case PINK -> PejelagartoSounds.PEJELAGARTO_HURT_SOUND_PINK;
            case ALBINO -> PejelagartoSounds.PEJELAGARTO_HURT_SOUND_ALBINO;
            case PLAINS, JUNGLE, SAND -> PejelagartoSounds.PEJELAGARTO_HURT_SOUND;
        };
    }

    private static SoundEvent deathSoundFor(PejelagartoEntity entity) {
        if (ModSounds.checkEasterEggSound(entity)) {
            return ModSounds.EASTER_EGG_DEATH;
        }
        return switch (entity.getVariant()) {
            case PINK -> PejelagartoSounds.PEJELAGARTO_DEATH_SOUND_PINK;
            case ALBINO -> PejelagartoSounds.PEJELAGARTO_DEATH_SOUND_ALBINO;
            case PLAINS, JUNGLE, SAND -> PejelagartoSounds.PEJELAGARTO_DEATH_SOUND;
        };
    }

    private static SoundEvent attackSoundFor(PejelagartoEntity entity) {
        return switch (entity.getVariant()) {
            case PINK -> PejelagartoSounds.PEJELAGARTO_ATTACK_SOUND_PINK;
            case ALBINO -> PejelagartoSounds.PEJELAGARTO_ATTACK_SOUND_ALBINO;
            case PLAINS, JUNGLE, SAND -> PejelagartoSounds.PEJELAGARTO_ATTACK_SOUND;
        };
    }
//endregion

//region ACCESSORS (used by goals, renderer, egg block)
    @Override
    public AnimationManager<PejelagartoEntity, PejelagartoAnimation> getAnimationManager() {
        return this.animationManager;
    }

    @SuppressWarnings("unchecked")
    private VariantTrait<PejelagartoEntity, PejelagartoVariant> variants() {
        return this.trait(VariantTrait.class);
    }

    public PejelagartoVariant getVariant() {
        return this.variants().getVariant();
    }

    public boolean isDehydrated() {
        return this.trait(MoistureTrait.class).isDehydrated();
    }

    public boolean isFullyHydrated() {
        return this.trait(MoistureTrait.class).isFullyHydrated();
    }

    /** Synced sitting state (for the sit animation). */
    public boolean getIsSitting() {
        return this.trait(SittableTrait.class).isSitting();
    }

    // Own synced flag, read by the animations (also replaces the vanilla "attacking" flag)
    public void setAttacking(boolean attacking) {
        this.dataTracker.set(ATTACKING, attacking);
    }

    public boolean isAttacking() {
        return this.dataTracker.get(ATTACKING);
    }
//endregion

//region RANGED ATTACK (forwarded to RangedProjectileTrait)
    @SuppressWarnings("unchecked")
    private RangedProjectileTrait<PejelagartoEntity> ranged() {
        return this.trait(RangedProjectileTrait.class);
    }

    @Override
    public void shootAt(LivingEntity target, float pullProgress) {
        this.ranged().shoot(this, target);
    }

    @Override
    public int getRangeAggroMaxAttackRange() {
        return this.ranged().getMaxRange();
    }

    @Override
    public int getRangeAggroMinAttackRange() {
        return this.ranged().getMinRange();
    }

    @Override
    // Asked every tick by the ranged attack goal: only albinos shoot, so check the variant before the trait
    public boolean canPerformRangedAttack() {
        return this.getVariant() == PejelagartoVariant.ALBINO && this.ranged().canShoot(this);
    }
//endregion
}
