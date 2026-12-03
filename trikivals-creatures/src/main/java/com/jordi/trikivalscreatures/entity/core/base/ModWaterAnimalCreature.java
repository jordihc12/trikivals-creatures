package com.jordi.trikivalscreatures.entity.core.base;

import net.minecraft.entity.EntityType;
import net.minecraft.entity.ai.pathing.PathNodeType;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.World;
import net.minecraft.world.WorldView;

/**
 * Base for animals that live in water (fish-like). Pair it with {@code SwimNavigation::new} in the
 * definition, and usually with WaterBreatherTrait + SwimPropulsionTrait.
 */
public abstract class ModWaterAnimalCreature extends ModAnimalCreature {

    protected ModWaterAnimalCreature(EntityType<? extends AnimalEntity> type, World world) {
        super(type, world);
        this.setPathfindingPenalty(PathNodeType.WATER, 0.0F);
    }

    // Like axolotls/fish: water inside the hitbox must not block spawning
    @Override
    public boolean canSpawn(WorldView world) {
        return world.doesNotIntersectEntities(this);
    }

    // AnimalEntity prefers bright grass blocks; in water every position is equally good
    @Override
    public float getPathfindingFavor(BlockPos pos, WorldView world) {
        return 0.0F;
    }

    @Override
    public boolean canBreatheInWater() {
        return true;
    }

    @Override
    public boolean isPushedByFluids() {
        return false;
    }
}
