package com.jordi.trikivalscreatures.entity.debug;

import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.SoundSet;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import com.jordi.trikivalscreatures.entity.core.base.ModTameableCreature;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviour;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviours;
import com.jordi.trikivalscreatures.entity.core.trait.BuckingTrait;
import com.jordi.trikivalscreatures.entity.core.trait.mount.MountTrait;
import com.jordi.trikivalscreatures.entity.core.trait.variants.VariantTrait;
import com.jordi.trikivalscreatures.entity.palgaster.PalgasterAnimator;
import com.jordi.trikivalscreatures.entity.palgaster.PalgasterCoat;
import com.jordi.trikivalscreatures.entity.palgaster.PalgasterLook;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvents;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * TEST ONLY - remove before release.
 * A castaño (brown) Palgaster on {@code ModTameableCreature} that spawns untamed, to try BuckingTrait (taming by
 * riding) with MountTrait. No spawn egg and no natural spawns: {@code /summon trikivals-creatures:bucking_test}
 * <ul>
 *     <li>Get on bare-back: it wanders with you and throws you off now and then until it's tamed (vanilla horse
 *     chance). Hearts when tamed; then saddle it and ride it like the Mount Test (one seat).</li>
 *     <li>Favourite food like a horse: sugar, wheat, apple, golden carrot, golden apple (temper + heal while
 *     untamed, heal only once tamed).</li>
 *     <li>To try the other taming options, change {@code .taming(...)} below: {@code steep()},
 *     {@code afterBucks(4)}, {@code afterRiding(30)}.</li>
 * </ul>
 */
public class BuckingTestEntity extends ModTameableCreature implements PalgasterLook {
    private static final TrackedData<Integer> COAT =
            DataTracker.registerData(BuckingTestEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<Boolean> BUCKING =
            DataTracker.registerData(BuckingTestEntity.class, TrackedDataHandlerRegistry.BOOLEAN);

    public static final CreatureDefinition<BuckingTestEntity> DEFINITION =
            CreatureDefinition.<BuckingTestEntity>builder("bucking_test", BuckingTestEntity::new, SpawnGroup.CREATURE)
                    // Same size and stats as the Palgaster
                    .dimensions(1.3f, 1.9f)
                    .configureType(type -> type.passengerAttachments(1.62f).maxTrackingRange(10))
                    .attributes(() -> AnimalEntity.createAnimalAttributes()
                            .add(EntityAttributes.MAX_HEALTH, 34.0)
                            .add(EntityAttributes.MOVEMENT_SPEED, 0.26)
                            .add(EntityAttributes.JUMP_STRENGTH, 0.8)
                            .add(EntityAttributes.STEP_HEIGHT, 1.1))
                    .traits(loadTraits())
                    .behaviours(loadBehaviours())
                    .sounds(SoundSet.<BuckingTestEntity>builder()
                            .ambient(SoundEvents.ENTITY_HORSE_AMBIENT)
                            .hurt(SoundEvents.ENTITY_HORSE_HURT)
                            .death(SoundEvents.ENTITY_HORSE_DEATH)
                            .build())
                    .build();

    /** Traits, in order: the first trait that uses a right click wins. */
    private static List<TraitSpec<BuckingTestEntity>> loadTraits() {
        return List.of(
                VariantTrait.<BuckingTestEntity, PalgasterCoat>builder(COAT, PalgasterCoat.VARIANTS)
                        .nbtKey("Coat")
                        .spec(),
                // Before the MountTrait, so feeding works instead of getting on
                BuckingTrait.<BuckingTestEntity>builder(BUCKING)
                        .taming(BuckingTrait.Taming.afterRiding(30))
                        .ridingBuckChance(0.2f) // afterRiding: higher = more throw-offs (harder to tame)
                        .maxTemper(100)
                        .temperPerBuck(5)
                        .rollEvery(50)
                        // Vanilla horse foods (temper, heal)
                        .favouriteFood(Items.SUGAR, 3, 1.0f)
                        .favouriteFood(Items.WHEAT, 3, 2.0f)
                        .favouriteFood(Items.APPLE, 3, 3.0f)
                        .favouriteFood(Items.GOLDEN_CARROT, 5, 4.0f)
                        .favouriteFood(Items.GOLDEN_APPLE, 10, 10.0f)
                        .showProgress(true) // TEST ONLY: taming counter above the hotbar
                        .angryAfterBuck(true) // no attack behaviour yet: nothing visible happens
                        .spec(),
                MountTrait.<BuckingTestEntity>builder()
                        .saddle(Items.SADDLE)
                        .rideWithoutSaddle(true) // needed by BuckingTrait (no saddle until tamed)
                        .jump(MountTrait.Jump.CHARGED)
                        .jumpSound(SoundEvents.ENTITY_HORSE_JUMP)
                        .spec());
    }

    /** AI goals, highest priority first. */
    private static List<Behaviour<BuckingTestEntity>> loadBehaviours() {
        return List.of(
                brain -> brain.addGoal(new SwimGoal(brain.entity())),
                Behaviours.escapeDanger(1.2, 5, 4),
                Behaviours.wander(0.6),
                Behaviours.lookAtPlayers(6.0f),
                Behaviours.lookAround());
    }

    private final PalgasterAnimator animator = new PalgasterAnimator(); // client only

    public BuckingTestEntity(EntityType<? extends TameableEntity> entityType, World world) {
        super(entityType, world);
    }

    // Always castaño, so it can't be mistaken for the other test mounts
    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason,
                                 @Nullable EntityData entityData) {
        EntityData data = super.initialize(world, difficulty, spawnReason, entityData);
        this.coats().setVariant(PalgasterCoat.CASTANO);
        return data;
    }

    @Override
    public void tick() {
        super.tick();
        if (this.getEntityWorld().isClient()) {
            this.animator.tick(this);
        }
    }

    //region PALGASTER LOOK (renderer)
    @SuppressWarnings("unchecked")
    private VariantTrait<BuckingTestEntity, PalgasterCoat> coats() {
        return this.trait(VariantTrait.class);
    }

    @SuppressWarnings("unchecked")
    private MountTrait<BuckingTestEntity> mount() {
        return this.trait(MountTrait.class);
    }

    @Override
    public PalgasterCoat getCoat() {
        return this.coats().getVariant();
    }

    @Override
    public boolean showsSaddle() {
        return this.mount().isSaddled(this);
    }

    @Override
    public PalgasterAnimator getPalgasterAnimator() {
        return this.animator;
    }
    //endregion
}
