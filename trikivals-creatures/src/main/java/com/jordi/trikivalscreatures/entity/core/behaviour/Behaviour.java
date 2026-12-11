package com.jordi.trikivalscreatures.entity.core.behaviour;

import net.minecraft.entity.mob.MobEntity;

/**
 * A reusable bundle of AI goals. A behaviour adds its goals and target goals to the
 * {@link IntelligenceManager}; the manager hands out priorities in the order behaviours are applied.
 * Ready-made behaviours live in {@code entity.core.behaviour.Behaviours}; a creature-specific one
 * can be a lambda: {@code brain -> brain.addGoal(new MyGoal(brain.entity()))}.
 */
@FunctionalInterface
public interface Behaviour<T extends MobEntity> {
    void apply(IntelligenceManager<T> brain);
}
