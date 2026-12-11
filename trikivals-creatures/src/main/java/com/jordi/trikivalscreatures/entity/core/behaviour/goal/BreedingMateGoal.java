package com.jordi.trikivalscreatures.entity.core.behaviour.goal;

import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.trait.breeding.BreedableTrait;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.server.world.ServerWorld;
import org.jetbrains.annotations.Nullable;

import java.util.EnumSet;

/**
 * Mate goal of {@link BreedableTrait}: while in love, looks for a partner the trait accepts
 * (same type, or one of its {@code partners}), walks to it and breeds after 3 seconds together.
 * Like vanilla's AnimalMateGoal, but the partner search runs ~every 10 ticks instead of every
 * evaluation, and it works across creature types.
 */
public class BreedingMateGoal<E extends AnimalEntity> extends Goal {
    private static final double SEARCH_RANGE = 8.0;
    private static final int SEARCH_INTERVAL = 5; // canStart runs every other tick: ~10 ticks
    private static final int MATING_TICKS = 60;

    private final E entity;
    private final BreedableTrait<E> trait;
    private final ServerWorld world;
    private final double speed;
    private @Nullable AnimalEntity mate;
    private int timer;
    private int searchCooldown;

    @SuppressWarnings("unchecked")
    public BreedingMateGoal(E entity, double speed) {
        this.entity = entity;
        this.trait = CreatureHost.traitOf(entity, BreedableTrait.class);
        if (this.trait == null) {
            throw new IllegalStateException(EntityType.getId(entity.getType()) + " uses Behaviours.breed(...)"
                    + " but has no BreedableTrait. Add it to the creature definition.");
        }
        this.trait.markHasMateGoal();
        this.world = getServerWorld(entity);
        this.speed = speed;
        this.setControls(EnumSet.of(Goal.Control.MOVE, Goal.Control.LOOK));
    }

    @Override
    public boolean canStart() {
        if (!this.trait.isInLove()) {
            return false;
        }
        if (this.searchCooldown > 0) {
            this.searchCooldown--;
            return false;
        }
        this.searchCooldown = SEARCH_INTERVAL;
        this.mate = this.findMate();
        return this.mate != null;
    }

    @Override
    public boolean shouldContinue() {
        return this.mate != null && this.timer < MATING_TICKS && !this.mate.isPanicking()
                && this.trait.canMateWith(this.entity, this.mate);
    }

    @Override
    public void stop() {
        this.mate = null;
        this.timer = 0;
    }

    @Override
    public void tick() {
        if (this.mate == null) return;
        this.entity.getLookControl().lookAt(this.mate, 10.0F, this.entity.getMaxLookPitchChange());
        this.entity.getNavigation().startMovingTo(this.mate, this.speed);
        this.timer++;
        if (this.timer >= this.getTickCount(MATING_TICKS) && this.entity.squaredDistanceTo(this.mate) < 9.0) {
            this.trait.breed(this.world, this.entity, this.mate);
        }
    }

    private @Nullable AnimalEntity findMate() {
        AnimalEntity best = null;
        double bestDistance = Double.MAX_VALUE;
        for (AnimalEntity other : this.world.getEntitiesByClass(AnimalEntity.class,
                this.entity.getBoundingBox().expand(SEARCH_RANGE), other -> other != this.entity)) {
            double distance = this.entity.squaredDistanceTo(other);
            if (distance < bestDistance && !other.isPanicking() && this.trait.canMateWith(this.entity, other)) {
                best = other;
                bestDistance = distance;
            }
        }
        return best;
    }
}
