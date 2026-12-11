package com.jordi.trikivalscreatures.entity.core.trait;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.util.ActionResult;
import net.minecraft.util.Hand;

import java.util.Optional;

/**
 * Right click a tamed creature with an empty hand to make it sit / stand up.
 * The sitting state is synced to the client (for the sit animation) through its own key,
 * kept in step by ModTameableCreature.setSitting. Pair it with Behaviours.sit().
 */
public final class SittableTrait<E extends TameableEntity> implements CreatureTrait<E> {
    private final E entity;
    private final TrackedData<Boolean> key;

    private SittableTrait(E entity, TrackedData<Boolean> key) {
        this.entity = entity;
        this.key = key;
    }

    /** @param key synced key declared by the entity class (BOOLEAN) */
    public static <E extends TameableEntity> TraitSpec<E> spec(TrackedData<Boolean> key) {
        return new TraitSpec<E>() {
            @Override
            public CreatureTrait<E> create(E entity) {
                return new SittableTrait<>(entity, key);
            }

            @Override
            public void initDataTracker(DataTracker.Builder builder) {
                builder.add(key, false);
            }
        };
    }

    /** Synced sitting state: use this on the client (animations). */
    public boolean isSitting() {
        return this.entity.getDataTracker().get(this.key);
    }

    public void sync(boolean sitting) {
        this.entity.getDataTracker().set(this.key, sitting);
    }

    @Override
    public Optional<ActionResult> interact(E entity, PlayerEntity player, Hand hand) {
        if (entity.isTamed() && player.getStackInHand(hand).isEmpty()) {
            entity.setSitting(!entity.isSitting());
            return Optional.of(ActionResult.SUCCESS);
        }
        return Optional.empty();
    }

    // Vanilla loads "Sitting" without calling setSitting, so sync it after loading
    @Override
    public void afterLoad(E entity) {
        this.sync(entity.isSitting());
    }
}
