package com.jordi.trikivalscreatures.entity.core.behaviour.goal;

import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.trait.breeding.EggLayingTrait;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.goal.MoveToTargetPosGoal;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.WorldView;

/**
 * Lay egg goal of {@link EggLayingTrait}: while carrying eggs, walks to the nearest valid spot,
 * stays there for the trait's laying time and lays the eggs (like turtles).
 */
public class LayEggGoal<E extends AnimalEntity> extends MoveToTargetPosGoal {
    private static final int MAX_Y_DIFFERENCE = 2;

    private final E entity;
    private final EggLayingTrait<E> eggs;
    private int layingProgress;

    @SuppressWarnings("unchecked")
    public LayEggGoal(E entity, double speed) {
        super(entity, speed, eggSearchRange(entity), MAX_Y_DIFFERENCE);
        this.entity = entity;
        this.eggs = CreatureHost.traitOf(entity, EggLayingTrait.class);
        this.eggs.markHasLayGoal();
    }

    private static int eggSearchRange(AnimalEntity entity) {
        EggLayingTrait<?> eggs = CreatureHost.traitOf(entity, EggLayingTrait.class);
        if (eggs == null) {
            throw new IllegalStateException(EntityType.getId(entity.getType()) + " uses Behaviours.layEggs(...)"
                    + " but has no EggLayingTrait. Add it to the creature definition.");
        }
        return eggs.getSearchRange();
    }

    @Override
    public boolean canStart() {
        return this.eggs.isCarryingEggs() && super.canStart();
    }

    @Override
    public boolean shouldContinue() {
        return this.eggs.isCarryingEggs() && super.shouldContinue();
    }

    @Override
    public void stop() {
        this.layingProgress = 0;
    }

    // Look again soon (vanilla waits 10-20 s between searches)
    @Override
    protected int getInterval(PathAwareEntity mob) {
        return toGoalTicks(20 + mob.getRandom().nextInt(20));
    }

    @Override
    public void tick() {
        super.tick();
        if (!this.hasReached()) {
            this.layingProgress = 0;
            return;
        }
        if (++this.layingProgress >= this.getTickCount(this.eggs.getLayingTicks())
                && this.entity.getEntityWorld() instanceof ServerWorld world) {
            this.eggs.layEggs(world, this.entity, this.targetPos.up());
            this.layingProgress = 0;
        }
    }

    @Override
    protected boolean isTargetPos(WorldView world, BlockPos pos) {
        return this.eggs.canNestOn(world, pos);
    }
}
