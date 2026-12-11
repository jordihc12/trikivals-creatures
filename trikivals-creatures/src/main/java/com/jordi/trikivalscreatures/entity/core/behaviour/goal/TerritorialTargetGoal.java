package com.jordi.trikivalscreatures.entity.core.behaviour.goal;

import net.minecraft.entity.LivingEntity;
import net.minecraft.entity.ai.TargetPredicate;
import net.minecraft.entity.ai.goal.ActiveTargetGoal;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.util.math.Box;
import org.jetbrains.annotations.Nullable;

import java.util.Comparator;
import java.util.List;

/**
 * Attacks a living entity that stays inside its territory (range) for a while (ticksToAggressive).
 * Kept cheap because every territorial creature runs it all the time:
 * - creatures that can't be territorial right now (CustomMeleeAttackMob.canBeTerritorial) never search;
 * - while an intruder is known, only that one is re-checked (no scan);
 * - a scan happens at most every SEARCH_INTERVAL ticks, cheap checks first, line of sight nearest-first.
 */
public class TerritorialTargetGoal<T extends LivingEntity> extends ActiveTargetGoal<T> {
    private static final int SEARCH_INTERVAL = 10;  // ticks between scans (vanilla targeting: about the same)
    private static final double VERTICAL_RANGE = 4.0; // blocks up/down searched, like vanilla

    private final CustomMeleeAttackMob attacker;
    private final double range;
    private final int ticksToAggressive;
    private final TargetPredicate attackable;

    private @Nullable LivingEntity intruder;
    private long intruderSince;      // world time the current intruder was first seen
    private long nextSearch = -1;    // world time of the next scan (-1 = not scheduled yet)

    public TerritorialTargetGoal(CustomMeleeAttackMob mob, Class<T> targetClass, float range, float ticksToAggressive) {
        super((MobEntity) mob, targetClass, true);
        this.attacker = mob;
        this.range = range;
        this.ticksToAggressive = Math.round(ticksToAggressive);
        // Attackable (not creative / spectator / invulnerable / same team) within the territory.
        // Line of sight is checked separately, only for the nearest candidates.
        this.attackable = TargetPredicate.createAttackable().setBaseMaxDistance(range).ignoreVisibility();
    }

    @Override
    public boolean shouldRunEveryTick() {
        return true;
    }

    @Override
    public boolean canStart() {
        // 1. Never territorial right now (e.g. plains or tamed Pejelagarto): no search at all
        if (!this.attacker.canBeTerritorial()) {
            this.intruder = null;
            return false;
        }
        long now = this.mob.getEntityWorld().getTime();

        // 2. Known intruder still there: one check instead of a scan
        if (!this.isValidIntruder(this.intruder)) {
            this.intruder = null;
            // 3. Scan at most every SEARCH_INTERVAL ticks; the first one at a random offset so a group
            //    of creatures doesn't scan on the same tick
            if (this.nextSearch < 0) {
                this.nextSearch = now + this.mob.getRandom().nextInt(SEARCH_INTERVAL);
            }
            if (now < this.nextSearch) return false;
            this.nextSearch = now + SEARCH_INTERVAL;

            this.intruder = this.findIntruder();
            if (this.intruder == null) return false;
            this.intruderSince = now;
        }

        // 4. Timer in world ticks: aggressive once the same intruder has stayed long enough
        if (now - this.intruderSince < this.ticksToAggressive) return false;
        this.setTargetEntity(this.intruder);
        return true;
    }

    private boolean isValidIntruder(@Nullable LivingEntity entity) {
        return entity != null && this.isCandidate(entity) && this.mob.canSee(entity);
    }

    // Cheap checks only (no raycast)
    private boolean isCandidate(LivingEntity entity) {
        return entity != this.mob
                && entity.isAlive()
                && this.attacker.canPerformMeleeAttack(entity)
                && this.mob.squaredDistanceTo(entity) <= this.range * this.range
                && this.canTrack(entity, this.attackable);
    }

    // Nearest candidate the creature can see: cheap filters first, then line of sight nearest-first,
    // stopping at the first visible one (vanilla raycasts every entity in range)
    private @Nullable LivingEntity findIntruder() {
        Box box = this.mob.getBoundingBox().expand(this.range, VERTICAL_RANGE, this.range);
        List<T> candidates = this.mob.getEntityWorld().getEntitiesByClass(this.targetClass, box, this::isCandidate);
        candidates.sort(Comparator.comparingDouble(this.mob::squaredDistanceTo));
        for (T candidate : candidates) {
            if (this.mob.canSee(candidate)) return candidate;
        }
        return null;
    }
}
