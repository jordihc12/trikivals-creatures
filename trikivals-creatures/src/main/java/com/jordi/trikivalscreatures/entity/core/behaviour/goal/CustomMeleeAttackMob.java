package com.jordi.trikivalscreatures.entity.core.behaviour.goal;

import net.minecraft.entity.LivingEntity;

public interface CustomMeleeAttackMob {
    int getMeleeAttackRange();

    boolean canPerformMeleeAttack(LivingEntity target);
}
