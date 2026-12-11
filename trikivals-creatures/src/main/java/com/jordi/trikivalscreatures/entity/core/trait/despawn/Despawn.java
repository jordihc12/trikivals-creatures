package com.jordi.trikivalscreatures.entity.core.trait.despawn;

import net.minecraft.entity.Bucketable;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.entity.passive.TameableEntity;

/**
 * Ready-made {@link DespawnCondition}s for {@link DespawnTrait}, like {@code Behaviours} for AI goals.
 * Each one says when the creature MAY despawn; vanilla's own rules (distance to players, name tags, picked-up
 * items, spawn group) always apply as well.
 * <pre>{@code
 * DespawnTrait.<MyCreature>builder()
 *         .condition(Despawn.unlessTamed().and(Despawn.afterTicks(24000)))
 *         .spec()
 * }</pre>
 * To copy a vanilla mob's despawn rules, first pick the matching spawn group in the creature definition
 * (CREATURE = like cows and horses, WATER_AMBIENT = like fish, MONSTER = like zombies): that decides most of them.
 */
public final class Despawn {
    private Despawn() {}

    /** No extra requirement: vanilla's rules only (the same as having no DespawnTrait). */
    public static DespawnCondition<MobEntity> always() {
        return creature -> true;
    }

    /** Never while tamed. */
    public static DespawnCondition<MobEntity> unlessTamed() {
        return creature -> !(creature instanceof TameableEntity tameable && tameable.isTamed());
    }

    /** Never after being let out of a bucket (vanilla fish behave like this). */
    public static DespawnCondition<MobEntity> unlessFromBucket() {
        return creature -> !(creature instanceof Bucketable bucketable && bucketable.isFromBucket());
    }

    /** Never while it has a custom name (vanilla already keeps name-tagged mobs; this also covers names set by code). */
    public static DespawnCondition<MobEntity> unlessNamed() {
        return creature -> !creature.hasCustomName();
    }

    /** Never while something rides it. */
    public static DespawnCondition<MobEntity> unlessRidden() {
        return creature -> !creature.hasPassengers();
    }

    /** Never while on a lead. */
    public static DespawnCondition<MobEntity> unlessLeashed() {
        return creature -> !creature.isLeashed();
    }

    /** Only once it has existed for at least this many ticks in this load (20 ticks = 1 s; like a wandering trader's visit). */
    public static DespawnCondition<MobEntity> afterTicks(int ticks) {
        return creature -> creature.age >= ticks;
    }

    /** Only where the light level (block or sky, 0-15) is at least this (e.g. night creatures leaving at dawn). */
    public static DespawnCondition<MobEntity> inLight(int minLevel) {
        return creature -> creature.getEntityWorld().getLightLevel(creature.getBlockPos()) >= minLevel;
    }

    /** Only where the light level (block or sky, 0-15) is at most this. */
    public static DespawnCondition<MobEntity> inDarkness(int maxLevel) {
        return creature -> creature.getEntityWorld().getLightLevel(creature.getBlockPos()) <= maxLevel;
    }

    /** Only while out of water (e.g. a water creature stranded on land). */
    public static DespawnCondition<MobEntity> outOfWater() {
        return creature -> !creature.isTouchingWater();
    }

    /**
     * Only when no player is within this many blocks. Vanilla already despawns by distance; use this for a different
     * distance. It searches for players, so it costs more than the other presets: combine it last with and().
     */
    public static DespawnCondition<MobEntity> noPlayerWithin(double blocks) {
        return creature -> creature.getEntityWorld().getClosestPlayer(creature, blocks) == null;
    }
}
