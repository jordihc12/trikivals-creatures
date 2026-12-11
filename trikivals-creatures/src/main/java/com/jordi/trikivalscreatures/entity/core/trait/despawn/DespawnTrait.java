package com.jordi.trikivalscreatures.entity.core.trait.despawn;

import com.jordi.trikivalscreatures.entity.core.CreatureTrait;
import com.jordi.trikivalscreatures.entity.core.TraitSpec;
import net.minecraft.entity.mob.MobEntity;

/**
 * A creature's own despawn rules, replacing the vanilla ones of its base class.
 * <ul>
 *     <li><b>No DespawnTrait</b>: the vanilla rules of the base class. Our bases extend AnimalEntity, so like cows the
 *     creature never despawns by distance (only name tags etc. matter). A future base on MobEntity would despawn like
 *     zombies, one on a fish class like fish. Costs nothing extra.</li>
 *     <li><b>With a DespawnTrait</b> (default {@code canDespawn(true)}): the creature despawns like a regular mob, by
 *     distance to the nearest player (instantly beyond the far range, with a random chance beyond the near range; the
 *     ranges come from its spawn group), but only when every {@code .condition(...)} allows it. Ready-made conditions
 *     in {@link Despawn}. The base class's own protections no longer apply, so add the ones you want (e.g.
 *     {@code Despawn.unlessTamed()}, {@code Despawn.unlessFromBucket()}).</li>
 *     <li>{@code .canDespawn(false)}: never despawns.</li>
 * </ul>
 * Vanilla's general rules still apply in every case: persistent mobs (name tag, picked-up items) and mobs riding
 * something never despawn, and nothing despawns with no player in the world.
 * <pre>{@code
 * .traits(
 *         DespawnTrait.<MyCreature>builder().canDespawn(false).spec(),                         // permanent
 *         DespawnTrait.<MyCreature>builder()                                                  // wild ones come and go
 *                 .condition(Despawn.unlessTamed().and(Despawn.unlessFromBucket()))
 *                 .spec())
 * }</pre>
 * Other traits can still keep a creature through preventsDespawn (BucketableTrait keeps creatures let out of a bucket).
 */
public final class DespawnTrait<E extends MobEntity> implements CreatureTrait<E> {
    private final boolean canDespawn;
    private final DespawnCondition<? super E> condition;

    private DespawnTrait(boolean canDespawn, DespawnCondition<? super E> condition) {
        this.canDespawn = canDespawn;
        this.condition = condition;
    }

    public static <E extends MobEntity> Builder<E> builder() {
        return new Builder<>();
    }

    @Override
    public boolean preventsDespawn(E entity) {
        return !this.canDespawn || !this.condition.mayDespawn(entity);
    }

    public static final class Builder<E extends MobEntity> {
        private boolean canDespawn = true;
        private DespawnCondition<? super E> condition = null;

        private Builder() {}

        /** False = never despawns. Default true (vanilla rules + conditions). */
        public Builder<E> canDespawn(boolean canDespawn) {
            this.canDespawn = canDespawn;
            return this;
        }

        /** An extra requirement to despawn. Several calls: all of them must allow it. */
        public Builder<E> condition(DespawnCondition<? super E> condition) {
            if (this.condition == null) {
                this.condition = condition;
            } else {
                DespawnCondition<? super E> previous = this.condition;
                this.condition = (DespawnCondition<E>) creature -> previous.mayDespawn(creature) && condition.mayDespawn(creature);
            }
            return this;
        }

        public TraitSpec<E> spec() {
            DespawnCondition<? super E> rule = this.condition != null ? this.condition : creature -> true;
            DespawnTrait<E> shared = new DespawnTrait<>(this.canDespawn, rule); // stateless: one for all
            return entity -> shared;
        }
    }
}
