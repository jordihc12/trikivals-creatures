package com.jordi.trikivalscreatures.entity.core.trait.breeding;

import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.PassiveEntity;
import net.minecraft.item.ItemStack;
import net.minecraft.server.world.ServerWorld;
import org.jetbrains.annotations.Nullable;

import java.util.function.BiFunction;

/**
 * What happens when two creatures breed. Set with {@code BreedableTrait.Builder#outcome};
 * without it the creature uses {@link #spawnBaby()}.
 * <p>
 * The trait takes care of everything around it (love mode, cooldowns, XP, stats and advancements),
 * so an outcome only does the creature-specific part. A custom one can be a lambda:
 * {@code (world, parent, partner) -> { ...; return null; }}
 */
@FunctionalInterface
public interface BreedingOutcome<E extends AnimalEntity> {

    /**
     * @param parent  the creature whose mate goal found the partner (it lays the egg, drops the item, ...)
     * @param partner the other parent (same type, or another type allowed with {@code partners(...)})
     * @return the baby that was born right now (for the "bred animals" advancement), or null
     */
    @Nullable PassiveEntity breed(ServerWorld world, E parent, AnimalEntity partner);

    /** Trait this outcome needs on the same creature. Checked when the creature spawns. */
    default @Nullable Class<?> requiredTrait() {
        return null;
    }

    //region READY-MADE OUTCOMES
    /** Default: a baby of the parent's type spawns next to it. */
    static <E extends AnimalEntity> BreedingOutcome<E> spawnBaby() {
        return spawnBaby((parent, partner) -> parent.getType());
    }

    /**
     * A baby spawns next to the parent; you choose its type (e.g. a hybrid for cross-species breeding:
     * {@code (a, b) -> a.getType() == b.getType() ? a.getType() : ModEntities.HYBRID}).
     */
    static <E extends AnimalEntity> BreedingOutcome<E> spawnBaby(BiFunction<E, AnimalEntity, EntityType<?>> childType) {
        return (world, parent, partner) -> {
            PassiveEntity baby = BreedableTrait.createBaby(world, parent, partner, childType.apply(parent, partner));
            if (baby != null) {
                world.spawnEntityAndPassengers(baby);
            }
            return baby;
        };
    }

    /** The parent drops an item (like the Sniffer egg). */
    static <E extends AnimalEntity> BreedingOutcome<E> dropItem(BiFunction<E, AnimalEntity, ItemStack> item) {
        return (world, parent, partner) -> {
            ItemStack stack = item.apply(parent, partner);
            if (!stack.isEmpty()) {
                parent.dropStack(world, stack);
            }
            return null;
        };
    }

    /**
     * The parent becomes pregnant with eggs and lays them later on a valid spot (like turtles).
     * Needs an {@link EggLayingTrait} and the {@code Behaviours.layEggs(...)} goal.
     * The babies are made right now (so they inherit from both parents) and wait inside the eggs.
     */
    static <E extends AnimalEntity> BreedingOutcome<E> layEggs() {
        return new BreedingOutcome<>() {
            @Override
            @SuppressWarnings("unchecked")
            public @Nullable PassiveEntity breed(ServerWorld world, E parent, AnimalEntity partner) {
                EggLayingTrait<E> eggs = CreatureHost.traitOf(parent, EggLayingTrait.class);
                if (eggs != null) {
                    eggs.conceive(world, parent, partner);
                }
                return null;
            }

            @Override
            public Class<?> requiredTrait() {
                return EggLayingTrait.class;
            }
        };
    }
    //endregion
}
