package com.jordi.trikivalscreatures.entity.debug;

import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.SoundSet;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import com.jordi.trikivalscreatures.entity.core.base.ModAnimalCreature;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviour;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviours;
import com.jordi.trikivalscreatures.entity.core.trait.mount.MountTrait;
import com.jordi.trikivalscreatures.entity.core.trait.mount.Seat;
import com.jordi.trikivalscreatures.entity.core.trait.mount.SeatLayout;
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
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * TEST ONLY - remove before release.
 * A palomino (yellow) Palgaster on a normal base ({@code ModAnimalCreature}, not the horse base), to try
 * MountTrait. No spawn egg and no natural spawns: {@code /summon trikivals-creatures:mount_test}
 * <ul>
 *     <li>Right click to get on bare-back (no control); right click with a saddle to put it on, then it steers.
 *     Shears take the saddle off (nobody riding).</li>
 *     <li>Horse controls and horse jump bar (Space). No sprint.</li>
 *     <li>Two fixed seats: driver (front) and a back seat. Click its front half to take the driver seat,
 *     the back half for the back seat. Only the driver seat steers.</li>
 * </ul>
 */
public class MountTestEntity extends ModAnimalCreature implements PalgasterLook {
    private static final TrackedData<Integer> COAT =
            DataTracker.registerData(MountTestEntity.class, TrackedDataHandlerRegistry.INTEGER);
    private static final TrackedData<String> SEATS =
            DataTracker.registerData(MountTestEntity.class, TrackedDataHandlerRegistry.STRING);

    public static final CreatureDefinition<MountTestEntity> DEFINITION =
            CreatureDefinition.<MountTestEntity>builder("mount_test", MountTestEntity::new, SpawnGroup.CREATURE)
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
                    .sounds(SoundSet.<MountTestEntity>builder()
                            .ambient(SoundEvents.ENTITY_HORSE_AMBIENT)
                            .hurt(SoundEvents.ENTITY_HORSE_HURT)
                            .death(SoundEvents.ENTITY_HORSE_DEATH)
                            .build())
                    .build();

    /** Traits, in order: the first trait that uses a right click wins. */
    private static List<TraitSpec<MountTestEntity>> loadTraits() {
        return List.of(
                VariantTrait.<MountTestEntity, PalgasterCoat>builder(COAT, PalgasterCoat.VARIANTS)
                        .nbtKey("Coat")
                        .spec(),
                MountTrait.<MountTestEntity>builder()
                        .saddle(Items.SADDLE)
                        .rideWithoutSaddle(true)        // bare-back like a horse: no control until saddled
                        .speedMultiplier(1.0)
                        .jump(MountTrait.Jump.CHARGED)
                        .jumpSound(SoundEvents.ENTITY_HORSE_JUMP)
                        .seats(SeatLayout.fixed(SEATS,
                                Seat.driver(new Vec3d(0.0, 1.62, 0.15)),
                                Seat.passenger(new Vec3d(0.0, 1.55, -0.6))))
                        .spec());
    }

    /** AI goals, highest priority first. */
    private static List<Behaviour<MountTestEntity>> loadBehaviours() {
        return List.of(
                brain -> brain.addGoal(new SwimGoal(brain.entity())),
                Behaviours.escapeDanger(1.2, 5, 4),
                Behaviours.wander(0.6),
                Behaviours.lookAtPlayers(6.0f),
                Behaviours.lookAround());
    }

    private final PalgasterAnimator animator = new PalgasterAnimator(); // client only

    public MountTestEntity(EntityType<? extends AnimalEntity> entityType, World world) {
        super(entityType, world);
    }

    // Always palomino, so it can't be mistaken for the other test mounts
    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason,
                                 @Nullable EntityData entityData) {
        EntityData data = super.initialize(world, difficulty, spawnReason, entityData);
        this.coats().setVariant(PalgasterCoat.PALOMINO);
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
    private VariantTrait<MountTestEntity, PalgasterCoat> coats() {
        return this.trait(VariantTrait.class);
    }

    @SuppressWarnings("unchecked")
    private MountTrait<MountTestEntity> mount() {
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
