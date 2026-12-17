package com.jordi.trikivalscreatures.entity.palgaster;

import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.SoundSet;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import com.jordi.trikivalscreatures.entity.core.base.ModAnimalCreature;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviour;
import com.jordi.trikivalscreatures.entity.core.behaviour.Behaviours;
import com.jordi.trikivalscreatures.entity.core.trait.mount.MountTrait;
import com.jordi.trikivalscreatures.entity.core.trait.variants.VariantTrait;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.ai.goal.SwimGoal;
import net.minecraft.entity.attribute.EntityAttributes;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.item.Items;
import net.minecraft.registry.tag.ItemTags;
import net.minecraft.sound.SoundEvents;
import net.minecraft.world.World;

import java.util.List;

/**
 * Palgaster: big feathered mount, built only from traits on the normal base ({@code ModAnimalCreature}).
 * <ul>
 *     <li>Riding (MountTrait): right click to get on bare-back (no control); right click with a saddle to put it
 *     on, then it steers like a horse (W / S / A / D, charged jump bar on Space). Shears take the saddle off
 *     (nobody riding). One seat. No horse inventory screen any more.</li>
 *     <li>Floats when ridden in water (entity tag {@code minecraft:can_float_while_ridden}).</li>
 *     <li>No taming: anyone can ride it. No breeding yet (no BreedableTrait).</li>
 *     <li>Each Palgaster has a coat colour (like horses); the beak and crest are always yellow. (VariantTrait)</li>
 *     <li>AI like the vanilla horse it replaced: swims, runs when hurt, follows golden carrots / golden apples
 *     ({@code #minecraft:horse_tempt_items}), wanders, looks at players.</li>
 * </ul>
 * Migrated from {@code ModHorseCreature} on 2026-12-03. Old saves keep their coat ("Coat") and saddle (vanilla
 * saddle equipment slot); the old horse data (Tame, Temper, Owner) is ignored.
 */
public class PalgasterEntity extends ModAnimalCreature implements PalgasterLook {

// SYNCED DATA (must be registered here, in the concrete class)
    private static final TrackedData<Integer> COAT =
            DataTracker.registerData(PalgasterEntity.class, TrackedDataHandlerRegistry.INTEGER);

// DEFINITION: all the pieces of the Palgaster
    public static final CreatureDefinition<PalgasterEntity> DEFINITION =
            withPalgasterPieces(CreatureDefinition.<PalgasterEntity>builder("palgaster", PalgasterEntity::new, SpawnGroup.CREATURE))
                    .build();

    /**
     * The Palgaster pieces, shared with creatures based on it (the climbing and flying test mounts).
     * Traits a subclass adds come after these (so after the MountTrait).
     */
    public static <T extends PalgasterEntity> CreatureDefinition.Builder<T> withPalgasterPieces(CreatureDefinition.Builder<T> builder) {
        return builder
                // A bit taller than the player
                .dimensions(1.3f, 1.9f)
                // Rider sits on the saddle seat (top of the seat at 23.25 px in the .bbmodel)
                .configureType(type -> type.passengerAttachments(1.45f).maxTrackingRange(10))
                .attributes(() -> AnimalEntity.createAnimalAttributes()
                        .add(EntityAttributes.MAX_HEALTH, 34.0)
                        .add(EntityAttributes.MOVEMENT_SPEED, 0.26)
                        .add(EntityAttributes.JUMP_STRENGTH, 0.8)
                        .add(EntityAttributes.STEP_HEIGHT, 1.1)
                        // Kept from the horse attributes it used before: safer, softer falls
                        .add(EntityAttributes.SAFE_FALL_DISTANCE, 6.0)
                        .add(EntityAttributes.FALL_DAMAGE_MULTIPLIER, 0.5))
                .traits(PalgasterEntity.<T>loadTraits())
                .behaviours(PalgasterEntity.<T>loadBehaviours())
                .sounds(SoundSet.<T>builder()
                        .ambient(SoundEvents.ENTITY_HORSE_AMBIENT)
                        .hurt(SoundEvents.ENTITY_HORSE_HURT)
                        .death(SoundEvents.ENTITY_HORSE_DEATH)
                        .build());
    }

    /** Traits, in order: the first trait that uses a right click wins. */
    private static <T extends PalgasterEntity> List<TraitSpec<T>> loadTraits() {
        return List.of(
                // Random coat, saved as "Coat" like before
                VariantTrait.<T, PalgasterCoat>builder(COAT, PalgasterCoat.VARIANTS)
                        .nbtKey("Coat")
                        .spec(),
                // Rides like a horse: bare-back allowed, steers once saddled, horse jump bar, one seat
                MountTrait.<T>builder()
                        .saddle(Items.SADDLE)
                        .rideWithoutSaddle(true)
                        .jump(MountTrait.Jump.CHARGED)
                        .jumpSound(SoundEvents.ENTITY_HORSE_JUMP)
                        .spec()
        );
    }

    /** Same AI as the vanilla horse goals it had (same order = same priorities). */
    private static <T extends PalgasterEntity> List<Behaviour<T>> loadBehaviours() {
        return List.of(
                brain -> brain.addGoal(new SwimGoal(brain.entity())),
                Behaviours.escapeDanger(1.2, 5, 4),
                Behaviours.tempt(1.25, stack -> stack.isIn(ItemTags.HORSE_TEMPT_ITEMS)),
                Behaviours.wander(0.7),
                Behaviours.lookAtPlayers(6.0f),
                Behaviours.lookAround()
        );
    }

    private final PalgasterAnimator animator = new PalgasterAnimator(); // client only

    public PalgasterEntity(EntityType<? extends AnimalEntity> entityType, World world) {
        super(entityType, world);
    }

//region CLIENT ANIMATION
    @Override
    public void tick() {
        super.tick();
        if (this.getEntityWorld().isClient()) {
            this.animator.tick(this);
        }
    }
//endregion

//region ACCESSORS (used by the renderer)
    @SuppressWarnings("unchecked")
    private VariantTrait<PalgasterEntity, PalgasterCoat> coats() {
        return this.trait(VariantTrait.class);
    }

    @SuppressWarnings("unchecked")
    private MountTrait<PalgasterEntity> mount() {
        return this.trait(MountTrait.class);
    }

    @Override
    public PalgasterCoat getCoat() {
        return this.coats().getVariant();
    }

    public void setCoat(PalgasterCoat coat) {
        this.coats().setVariant(coat);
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
