package com.jordi.trikivalscreatures.entity.dracopez;

import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.SoundSet;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import com.jordi.trikivalscreatures.entity.core.base.ModWaterAnimalCreature;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviour;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviours;
import com.jordi.trikivalscreatures.entity.core.capability.BucketableCreature;
import com.jordi.trikivalscreatures.entity.core.trait.BucketableTrait;
import com.jordi.trikivalscreatures.entity.core.trait.DyeableTrait;
import com.jordi.trikivalscreatures.entity.core.trait.PanicOnHitTrait;
import com.jordi.trikivalscreatures.entity.core.trait.RandomSizeTrait;
import com.jordi.trikivalscreatures.entity.core.trait.SwimPropulsionTrait;
import com.jordi.trikivalscreatures.entity.core.trait.WaterBreatherTrait;
import com.jordi.trikivalscreatures.entity.core.trait.breeding.BreedableTrait;
import com.jordi.trikivalscreatures.entity.core.trait.despawn.Despawn;
import com.jordi.trikivalscreatures.entity.core.trait.despawn.DespawnTrait;
import com.jordi.trikivalscreatures.entity.core.anim.AnimationManager;
import com.jordi.trikivalscreatures.entity.core.anim.AnimationRules;
import com.jordi.trikivalscreatures.entity.core.anim.Motion;
import com.jordi.trikivalscreatures.entity.dracopez.ai.DracoPezCuriousGoal;
import com.jordi.trikivalscreatures.entity.dracopez.ai.DracoPezMoveControl;
import com.jordi.trikivalscreatures.entity.dracopez.ai.DracoPezPanicGoal;
import com.jordi.trikivalscreatures.entity.dracopez.anims.DracoPezAnimation;
import com.jordi.trikivalscreatures.items.ModItems;
import net.minecraft.block.Blocks;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnLocationTypes;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.pathing.SwimNavigation;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.FluidTags;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.sound.SoundEvents;
import net.minecraft.util.DyeColor;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.random.Random;
import net.minecraft.world.World;
import net.minecraft.world.WorldAccess;
import net.minecraft.world.biome.BiomeKeys;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * DracoPez: pequeño dragón de agua, pasivo.
 * - Solo vive en el agua. Fuera de ella da saltos como un pez y acaba muriendo.  (WaterBreatherTrait)
 * - Huye a toda velocidad de los jugadores, salvo si llevan bayas luminosas: entonces se acerca,
 *   rodea al jugador un par de veces y se queda quieto curioseando.             (behaviours + custom goals)
 * - Se reproduce con bayas luminosas.                                             (BreedableTrait)
 * - Se le pueden teñir las aletas con tinte (como la lana de las ovejas).         (DyeableTrait)
 * - Se puede coger con un cubo de agua (guarda tamaño y color de aletas).         (BucketableTrait)
 * - Cada ejemplar tiene un tamaño distinto: de 1,5 a 2 bloques de largo (las crías, 0,75). (RandomSizeTrait)
 */
public class DracoPezEntity extends ModWaterAnimalCreature implements BucketableCreature {

// SYNCED DATA (must be registered here, in the concrete class)
    private static final TrackedData<Integer> FIN_COLOR =
            DataTracker.registerData(DracoPezEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> FROM_BUCKET =
            DataTracker.registerData(DracoPezEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

// SIZE
    // Length of the model at scale 1 (33 model pixels = 2.0625 blocks)
    public static final float MODEL_LENGTH_BLOCKS = 33.0F / 16.0F;
    public static final float MIN_LENGTH_BLOCKS = 1.5F;
    public static final float MAX_LENGTH_BLOCKS = 2.0F;
    public static final float BABY_LENGTH_BLOCKS = 0.75F;
    public static final float MIN_SCALE = MIN_LENGTH_BLOCKS / MODEL_LENGTH_BLOCKS;
    public static final float MAX_SCALE = MAX_LENGTH_BLOCKS / MODEL_LENGTH_BLOCKS;
    public static final float BABY_SCALE = BABY_LENGTH_BLOCKS / MODEL_LENGTH_BLOCKS;

    public static final float CURIOUS_RANGE = 12.0F;

// SWIM SPEEDS ("gears"). Multipliers passed to goals / move control. Blocks per second ~= 2 x multiplier:
// CALM ~1.2 blocks/s, CURIOUS (circling the player) ~1.6 blocks/s, FLEE ~4-5 blocks/s
    public static final double SPEED_CALM = 0.6;
    public static final double SPEED_CURIOUS = 0.8;
    public static final double SPEED_FLEE_SLOW = 2.0;
    public static final double SPEED_FLEE_FAST = 2.5;
    // After being hit: ~6 blocks/s for PANIC_TICKS
    public static final double SPEED_PANIC = 3.0;
    public static final int PANIC_TICKS = 100; // 5 seconds
    // Movement per tick above which the swim animation plays at double speed (fleeing)
    public static final double FAST_SWIM_THRESHOLD = 0.13;

// ANIMATIONS (first matching rule wins)
    private static final AnimationRules<DracoPezEntity, DracoPezAnimation> ANIMATIONS =
            AnimationRules.<DracoPezEntity, DracoPezAnimation>builder()
                    .when(entity -> !entity.isTouchingWater(), DracoPezAnimation.FLOP)
                    .when(Motion.fasterThan(FAST_SWIM_THRESHOLD), DracoPezAnimation.SWIM_FAST)
                    .when(Motion.moving(), DracoPezAnimation.SWIM)
                    .otherwise(DracoPezAnimation.IDLE_WATER);

// DEFINITION: all the pieces of the DracoPez
    public static final CreatureDefinition<DracoPezEntity> DEFINITION =
            CreatureDefinition.<DracoPezEntity>builder("dracopez", DracoPezEntity::new, SpawnGroup.WATER_AMBIENT)
                    // Hitbox at scale 1. The real size depends on each DracoPez (SCALE attribute)
                    .dimensions(1.0f, 0.5f)
                    .attributes(() -> AnimalEntity.createMobAttributes()
                            .add(EntityAttributes.MAX_HEALTH, 10.0F)
                            .add(EntityAttributes.MOVEMENT_SPEED, 1.0F)
                            .add(EntityAttributes.TEMPT_RANGE, CURIOUS_RANGE))
                    .navigation(SwimNavigation::new)
                    .traits(loadTraits())
                    .behaviours(loadBehaviours())
                    .sounds(SoundSet.<DracoPezEntity>builder()
                            .ambient(SoundEvents.ENTITY_TROPICAL_FISH_AMBIENT)
                            .hurt(SoundEvents.ENTITY_TROPICAL_FISH_HURT)
                            .death(SoundEvents.ENTITY_TROPICAL_FISH_DEATH)
                            // Splashes while swimming near the surface, like vanilla fish
                            .swim(SoundEvents.ENTITY_FISH_SWIM)
                            .build())
                    // Warm waters and the water of lush caves (where glow berries grow), at least 2 blocks deep
                    .spawnRules(SpawnLocationTypes.IN_WATER, DracoPezEntity::canSpawn, 6, 1, 3,
                            BiomeKeys.WARM_OCEAN, BiomeKeys.LUKEWARM_OCEAN, BiomeKeys.DEEP_LUKEWARM_OCEAN, BiomeKeys.LUSH_CAVES)
                    .build();

    /** Pieces (order matters for right click: dye first, then bucket, then breeding). */
    private static List<TraitSpec<DracoPezEntity>> loadTraits() {
        return List.of(
                // Small (1.5-1.65 blocks) 40%, medium (1.65-1.85 blocks) 40%, large (1.85-2 blocks) 20%
                RandomSizeTrait.sizes(MODEL_LENGTH_BLOCKS)
                        .lengthRange(MIN_LENGTH_BLOCKS, MAX_LENGTH_BLOCKS)
                        .babyLength(BABY_LENGTH_BLOCKS)
                        .band(4, 1.5F, 1.65F)
                        .band(4, 1.65F, 1.85F)
                        .band(2, 1.85F, 2.0F)
                        .inheritanceJitter(0.1F)
                        .spec(),
                DyeableTrait.spec(FIN_COLOR, "FinColor", DracoPezEntity::randomNaturalFinColor),
                BucketableTrait.spec(FROM_BUCKET, () -> new ItemStack(ModItems.DRACOPEZ_BUCKET),
                        SoundEvents.ITEM_BUCKET_FILL_FISH),
                WaterBreatherTrait.fish(SoundEvents.ENTITY_TROPICAL_FISH_FLOP),
                SwimPropulsionTrait.spec(),
                PanicOnHitTrait.spec(PANIC_TICKS),
                // Breeds with glow berries: a baby spawns (its size is inherited from both parents)
                BreedableTrait.<DracoPezEntity>builder(Items.GLOW_BERRIES).spec(),
                // Despawns like vanilla fish (WATER_AMBIENT ranges), except once let out of a bucket or named.
                // Bred ones can despawn too, as in vanilla. Keeps the water-ambient mob cap free for vanilla fish.
                DespawnTrait.<DracoPezEntity>builder()
                        .condition(Despawn.unlessFromBucket().and(Despawn.unlessNamed()))
                        .spec()
        );
    }

    /** AI, highest priority first. */
    private static List<Behaviour<DracoPezEntity>> loadBehaviours() {
        return List.of(
                // When hit: darts away from the attacker at full speed for a few seconds
                brain -> brain.addGoal(new DracoPezPanicGoal(brain.entity())),
                // Runs away at full speed from any player that is NOT holding glow berries
                Behaviours.fleeFrom(PlayerEntity.class, 8.0F, SPEED_FLEE_SLOW, SPEED_FLEE_FAST,
                        living -> !living.isSpectator() && !isAttractedBy(living)),
                Behaviours.breed(SPEED_CALM),
                // Holding glow berries: approaches slowly and keeps circling around the player
                brain -> brain.addGoal(new DracoPezCuriousGoal(brain.entity(), CURIOUS_RANGE)),
                Behaviours.followParent(SPEED_CALM * 1.1),
                // Calm random swimming like fish: picks a random spot, swims there, stops a few seconds, repeats
                Behaviours.swimAround(SPEED_CALM, 80),
                Behaviours.lookAround()
        );
    }

    private final AnimationManager<DracoPezEntity, DracoPezAnimation> animationManager =
            new AnimationManager<>(this, DracoPezAnimation.class, ANIMATIONS);

    public DracoPezEntity(EntityType<? extends AnimalEntity> entityType, World world) {
        super(entityType, world);
        this.moveControl = new DracoPezMoveControl(this);
    }

//region UNIQUE RULES
    public static boolean canSpawn(EntityType<DracoPezEntity> entity, WorldAccess world, SpawnReason spawnReason, BlockPos pos, Random random) {
        return world.getFluidState(pos).isIn(FluidTags.WATER)
                && world.getFluidState(pos.down()).isIn(FluidTags.WATER)
                && world.getBlockState(pos.up()).isOf(Blocks.WATER);
    }

    private static DyeColor randomNaturalFinColor(Random random) {
        // Like guppies: lots of colors. White is a bit more common.
        if (random.nextInt(4) == 0) {
            return DyeColor.WHITE;
        }
        DyeColor[] colors = DyeColor.values();
        return colors[random.nextInt(colors.length)];
    }

    /** True if this player makes the DracoPez curious instead of scared. */
    public static boolean isAttractedBy(LivingEntity entity) {
        return entity instanceof PlayerEntity player && !player.isSpectator() && player.isHolding(Items.GLOW_BERRIES);
    }

    // Babies born from breeding never despawn
    @Override
    public @Nullable PassiveEntity createChild(ServerWorld world, PassiveEntity mate) {
        PassiveEntity baby = super.createChild(world, mate);
        if (baby != null) {
            baby.setPersistent();
        }
        return baby;
    }
//endregion

//region ACCESSORS (used by goals, renderer and bucket item)
    @Override
    public AnimationManager<DracoPezEntity, DracoPezAnimation> getAnimationManager() {
        return this.animationManager;
    }

    public DyeColor getFinColor() {
        return this.trait(DyeableTrait.class).getColor();
    }

    public void setFinColor(DyeColor color) {
        this.trait(DyeableTrait.class).setColor(color);
    }

    public float getAdultScale() {
        return this.trait(RandomSizeTrait.class).getAdultScale();
    }

    /** Length in blocks of this DracoPez once it's an adult. */
    public float getAdultLengthBlocks() {
        return this.trait(RandomSizeTrait.class).getAdultLength();
    }

    public boolean isInPanic() {
        return this.trait(PanicOnHitTrait.class).isInPanic();
    }

    public @Nullable LivingEntity getPanicSource() {
        return this.trait(PanicOnHitTrait.class).getPanicSource();
    }
//endregion
}
