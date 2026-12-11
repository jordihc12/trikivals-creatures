package com.jordi.trikivalscreatures.entity.core.trait.despawn;

import net.minecraft.entity.mob.MobEntity;

/**
 * An extra requirement for a creature to despawn, on top of vanilla's own rules (distance to players, name tags,
 * picked-up items, spawn group). True = the creature may despawn now; false = keep it.
 * <p>
 * Ready-made ones are in {@link Despawn}; combine them with {@link #and}, {@link #or} and {@link #negate}, or write
 * a lambda: {@code creature -> !creature.isBaby()}.
 * <p>
 * Called at least twice per tick for every creature that has it, so keep it cheap (no entity searches every call).
 */
@FunctionalInterface
public interface DespawnCondition<E extends MobEntity> {
    boolean mayDespawn(E creature);

    /** Both must allow despawning. */
    default DespawnCondition<E> and(DespawnCondition<? super E> other) {
        return creature -> this.mayDespawn(creature) && other.mayDespawn(creature);
    }

    /** Either one is enough. */
    default DespawnCondition<E> or(DespawnCondition<? super E> other) {
        return creature -> this.mayDespawn(creature) || other.mayDespawn(creature);
    }

    /** The opposite: e.g. {@code Despawn.outOfWater().negate()} = only while in water. */
    default DespawnCondition<E> negate() {
        return creature -> !this.mayDespawn(creature);
    }
}
