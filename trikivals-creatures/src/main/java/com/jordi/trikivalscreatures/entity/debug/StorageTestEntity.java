package com.jordi.trikivalscreatures.entity.debug;

import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.SoundSet;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import com.jordi.trikivalscreatures.entity.core.base.ModAnimalCreature;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviour;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviours;
import com.jordi.trikivalscreatures.entity.core.trait.mount.MountTrait;
import com.jordi.trikivalscreatures.entity.core.trait.storage.StorageMountTrait;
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
import net.minecraft.item.Items;
import net.minecraft.sound.SoundEvents;
import net.minecraft.item.ItemStack;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * TEST ONLY - remove before release.
 * A tordo (grey dapple) Palgaster on a normal base ({@code ModAnimalCreature}) to try StorageMountTrait (paged storage
 * with upgrades) together with MountTrait. No spawn egg and no natural spawns:
 * {@code /summon trikivals-creatures:storage_test}
 * <ul>
 *     <li>Right click with a chest or barrel: attaches storage (1 page of 27 slots). Debug Storage Upgrade I / II add
 *     1 / 2 pages, up to 5 pages.</li>
 *     <li>E while riding, or sneak + right click from the ground: opens it (◀ ▶ change page).</li>
 *     <li>Sneak + left click with the storage empty: removes it (storage item and upgrades drop).</li>
 *     <li>Rides like the Mount Test (bare-back allowed, steers once saddled, one seat).</li>
 * </ul>
 */
public class StorageTestEntity extends ModAnimalCreature implements PalgasterLook {
    private static final TrackedData<Integer> COAT =
            DataTracker.registerData(StorageTestEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<ItemStack> STORAGE =
            DataTracker.registerData(StorageTestEntity.class, TrackedDataHandlerRegistry.ITEM_STACK);

    public static final CreatureDefinition<StorageTestEntity> DEFINITION =
            CreatureDefinition.<StorageTestEntity>builder("storage_test", StorageTestEntity::new, SpawnGroup.CREATURE)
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
                    .sounds(SoundSet.<StorageTestEntity>builder()
                            .ambient(SoundEvents.ENTITY_HORSE_AMBIENT)
                            .hurt(SoundEvents.ENTITY_HORSE_HURT)
                            .death(SoundEvents.ENTITY_HORSE_DEATH)
                            .build())
                    .build();

    /** Traits, in order: the first trait that uses a right click wins. */
    private static List<TraitSpec<StorageTestEntity>> loadTraits() {
        return List.of(
                VariantTrait.<StorageTestEntity, PalgasterCoat>builder(COAT, PalgasterCoat.VARIANTS)
                        .nbtKey("Coat")
                        .spec(),
                // Before the MountTrait, so storage items and upgrades aren't taken as getting on
                StorageMountTrait.<StorageTestEntity>builder(STORAGE)
                        .rowsPerPage(3)                          // 27 slots per page
                        .storageItems(Items.CHEST, Items.BARREL) // each gives 1 page
                        .maxPages(5)
                        .spec(),
                MountTrait.<StorageTestEntity>builder()
                        .saddle(Items.SADDLE)
                        .rideWithoutSaddle(true)
                        .jump(MountTrait.Jump.CHARGED)
                        .jumpSound(SoundEvents.ENTITY_HORSE_JUMP)
                        .spec());
    }

    /** AI goals, highest priority first. */
    private static List<Behaviour<StorageTestEntity>> loadBehaviours() {
        return List.of(
                brain -> brain.addGoal(new SwimGoal(brain.entity())),
                Behaviours.escapeDanger(1.2, 5, 4),
                Behaviours.wander(0.6),
                Behaviours.lookAtPlayers(6.0f),
                Behaviours.lookAround());
    }

    private final PalgasterAnimator animator = new PalgasterAnimator(); // client only

    public StorageTestEntity(EntityType<? extends AnimalEntity> entityType, World world) {
        super(entityType, world);
    }

    // Always tordo, so it can't be mistaken for the other test mounts
    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason,
                                 @Nullable EntityData entityData) {
        EntityData data = super.initialize(world, difficulty, spawnReason, entityData);
        this.coats().setVariant(PalgasterCoat.TORDO);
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
    private VariantTrait<StorageTestEntity, PalgasterCoat> coats() {
        return this.trait(VariantTrait.class);
    }

    @SuppressWarnings("unchecked")
    private MountTrait<StorageTestEntity> mount() {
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
