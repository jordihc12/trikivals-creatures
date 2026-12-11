package com.jordi.trikivalscreatures.entity.core.behaviour;

import net.minecraft.entity.ai.goal.Goal;
import net.minecraft.entity.mob.MobEntity;

import java.util.List;

/**
 * Fills the goal and target selectors of a mob, handing out priorities automatically:
 * every call to addGoal / addGoals takes the next priority (0, 1, 2, ...), and the same for targets.
 * <p>
 * Goals are normally added through {@link Behaviour}s declared in the creature definition, so
 * no subclass per creature is needed anymore.
 */
public class IntelligenceManager<T extends MobEntity> {
    private final T entity;
    private int goalPriority = 0;
    private int targetPriority = 0;

    public IntelligenceManager(T entity) {
        this.entity = entity;
    }

    public T entity() {
        return this.entity;
    }

    /** Adds a goal with the next priority. */
    public IntelligenceManager<T> addGoal(Goal goal) {
        this.entity.goalSelector.add(this.goalPriority++, goal);
        return this;
    }

    /** Adds several goals sharing ONE priority (they compete as equals). */
    public IntelligenceManager<T> addGoals(Goal... goals) {
        for (Goal goal : goals) {
            this.entity.goalSelector.add(this.goalPriority, goal);
        }
        this.goalPriority++;
        return this;
    }

    /** Adds a target goal with the next target priority. */
    public IntelligenceManager<T> addTarget(Goal goal) {
        this.entity.targetSelector.add(this.targetPriority++, goal);
        return this;
    }

    /** Adds several target goals sharing ONE target priority. */
    public IntelligenceManager<T> addTargets(Goal... goals) {
        for (Goal goal : goals) {
            this.entity.targetSelector.add(this.targetPriority, goal);
        }
        this.targetPriority++;
        return this;
    }

    /** Leaves a gap in the goal priorities (handy to keep numbers stable while experimenting). */
    public IntelligenceManager<T> skipGoalPriority() {
        this.goalPriority++;
        return this;
    }

    public IntelligenceManager<T> apply(Behaviour<T> behaviour) {
        behaviour.apply(this);
        return this;
    }

    /** Applies every behaviour in order. Called by the creature base classes from initGoals(). */
    public static <T extends MobEntity> void setup(T entity, List<Behaviour<T>> behaviours) {
        IntelligenceManager<T> brain = new IntelligenceManager<>(entity);
        for (Behaviour<T> behaviour : behaviours) {
            brain.apply(behaviour);
        }
    }
}
