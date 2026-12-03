package com.jordi.trikivalscreatures.entity.core;

import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.mob.MobEntity;

/**
 * A configured piece, shared by every entity of a creature type.
 * It creates one {@link CreatureTrait} per entity and declares the default values of the
 * synced data the trait uses.
 * <p>
 * Synced keys (TrackedData) must be registered in the static initializer of the concrete
 * entity class, so the entity declares them and passes them into the spec.
 */
@FunctionalInterface
public interface TraitSpec<E extends MobEntity> {
    CreatureTrait<E> create(E entity);

    /** Adds the default values of the synced keys this trait uses. */
    default void initDataTracker(DataTracker.Builder builder) {}
}
