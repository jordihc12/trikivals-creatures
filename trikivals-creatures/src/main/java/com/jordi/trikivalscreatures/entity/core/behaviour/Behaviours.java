package com.jordi.trikivalscreatures.entity.core.behaviour;

import com.jordi.trikivalscreatures.entity.core.behaviour.goal.BreedingMateGoal;
import com.jordi.trikivalscreatures.entity.core.behaviour.goal.CustomEscapeDangerGoal;
import com.jordi.trikivalscreatures.entity.core.behaviour.goal.CustomMeleeAttackMob;
import com.jordi.trikivalscreatures.entity.core.behaviour.goal.CustomRangedAttackGoal;
import com.jordi.trikivalscreatures.entity.core.behaviour.goal.CustomRangedAttackMob;
import com.jordi.trikivalscreatures.entity.core.behaviour.goal.FollowOwnerNoTeleportGoal;
import com.jordi.trikivalscreatures.entity.core.behaviour.goal.LayEggGoal;
import com.jordi.trikivalscreatures.entity.core.behaviour.goal.TerritorialTargetGoal;
import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.goal.FleeEntityGoal;
import net.minecraft.entity.ai.goal.FollowParentGoal;
import net.minecraft.entity.ai.goal.LookAroundGoal;
import net.minecraft.entity.ai.goal.LookAtEntityGoal;
import net.minecraft.entity.ai.goal.RevengeGoal;
import net.minecraft.entity.ai.goal.SitGoal;
import net.minecraft.entity.ai.goal.SwimAroundGoal;
import net.minecraft.entity.ai.goal.TemptGoal;
import net.minecraft.entity.ai.goal.WanderAroundGoal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.mob.PathAwareEntity;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.entity.passive.TameableEntity;
import net.minecraft.entity.player.PlayerEntity;
import net.minecraft.item.ItemStack;

import java.util.function.Predicate;

/**
 * Catalog of ready-made behaviours. Each one adds one goal (or a target goal) at the next priority,
 * so the order in the creature definition is the priority order.
 */
public final class Behaviours {
    private Behaviours() {}

    //region MOVEMENT
    public static <T extends PathAwareEntity> Behaviour<T> wander(double speed) {
        return brain -> brain.addGoal(new WanderAroundGoal(brain.entity(), speed));
    }

    /** Fish-like: picks a random spot in the water, swims there, waits, repeats. */
    public static <T extends PathAwareEntity> Behaviour<T> swimAround(double speed, int interval) {
        return brain -> brain.addGoal(new SwimAroundGoal(brain.entity(), speed, interval));
    }

    public static <T extends MobEntity> Behaviour<T> lookAround() {
        return brain -> brain.addGoal(new LookAroundGoal(brain.entity()));
    }

    public static <T extends MobEntity> Behaviour<T> lookAtPlayers(float range) {
        return brain -> brain.addGoal(new LookAtEntityGoal(brain.entity(), PlayerEntity.class, range));
    }
    //endregion

    //region SURVIVAL
    /** Runs from entities of that type that match the predicate. */
    public static <T extends PathAwareEntity, L extends LivingEntity> Behaviour<T> fleeFrom(
            Class<L> type, float distance, double slowSpeed, double fastSpeed, Predicate<LivingEntity> when) {
        return brain -> brain.addGoal(new FleeEntityGoal<>(brain.entity(), type, distance, slowSpeed, fastSpeed, when));
    }

    /** Runs away when hurt, looking for a spot within the given ranges. */
    public static <T extends PathAwareEntity> Behaviour<T> escapeDanger(double speed, int horizontalRange, int verticalRange) {
        return brain -> brain.addGoal(new CustomEscapeDangerGoal(brain.entity(), speed, horizontalRange, verticalRange));
    }
    //endregion

    //region SOCIAL
    /** Finds a partner while in love and breeds. Needs a BreedableTrait. */
    public static <T extends AnimalEntity> Behaviour<T> breed(double speed) {
        return brain -> brain.addGoal(new BreedingMateGoal<>(brain.entity(), speed));
    }

    /** Walks to a valid spot and lays the carried eggs. Needs an EggLayingTrait. */
    public static <T extends AnimalEntity> Behaviour<T> layEggs(double speed) {
        return brain -> brain.addGoal(new LayEggGoal<>(brain.entity(), speed));
    }

    public static <T extends AnimalEntity> Behaviour<T> followParent(double speed) {
        return brain -> brain.addGoal(new FollowParentGoal(brain.entity(), speed));
    }

    public static <T extends PathAwareEntity> Behaviour<T> tempt(double speed, Predicate<ItemStack> item) {
        return brain -> brain.addGoal(new TemptGoal(brain.entity(), speed, item, false));
    }
    //endregion

    //region PETS
    /** Pair it with SittableTrait. */
    public static <T extends TameableEntity> Behaviour<T> sit() {
        return brain -> brain.addGoal(new SitGoal(brain.entity()));
    }

    /** Follows its owner by walking/swimming (no teleport). */
    public static <T extends TameableEntity> Behaviour<T> followOwner(double speed, float minDistance, float maxDistance) {
        return brain -> brain.addGoal(new FollowOwnerNoTeleportGoal(brain.entity(), speed, minDistance, maxDistance));
    }
    //endregion

    //region COMBAT
    /** Pair it with RangedProjectileTrait. Uses the creature's CustomRangedAttackMob ranges. */
    public static <T extends PathAwareEntity & CustomRangedAttackMob> Behaviour<T> rangedAttack(
            double speed, int intervalTicks, float maxShootRange) {
        return brain -> {
            T entity = brain.entity();
            brain.addGoal(new CustomRangedAttackGoal(entity, speed, entity.getRangeAggroMaxAttackRange(),
                    entity.getRangeAggroMinAttackRange(), intervalTicks, maxShootRange));
        };
    }

    /** Target goal: fights back whoever hurts it. */
    public static <T extends PathAwareEntity> Behaviour<T> revenge() {
        return brain -> brain.addTarget(new RevengeGoal(brain.entity()));
    }

    /** Target goal: attacks living entities that stay within {@code range} for {@code interval} ticks. */
    public static <T extends MobEntity & CustomMeleeAttackMob> Behaviour<T> territorial(float range, float interval) {
        return brain -> brain.addTarget(new TerritorialTargetGoal<>(brain.entity(), LivingEntity.class, range, interval));
    }
    //endregion
}
