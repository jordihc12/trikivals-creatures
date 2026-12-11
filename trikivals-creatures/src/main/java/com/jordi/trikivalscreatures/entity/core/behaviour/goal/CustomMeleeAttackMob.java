package com.jordi.trikivalscreatures.entity.core.behaviour.goal;

import net.minecraft.entity.LivingEntity;

public interface CustomMeleeAttackMob {
    int getMeleeAttackRange();

    boolean canPerformMeleeAttack(LivingEntity target);

    /** False = never territorial right now: TerritorialTargetGoal skips its search entirely. Keep it cheap. */
    default boolean canBeTerritorial() {
        return true;
    }
}
