package com.jordi.trikivalscreatures.entity.debug;

import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.trait.ClimberTrait;
import com.jordi.trikivalscreatures.entity.core.trait.FlyingTrait;
import com.jordi.trikivalscreatures.entity.palgaster.PalgasterCoat;
import com.jordi.trikivalscreatures.entity.palgaster.PalgasterEntity;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnReason;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import org.jetbrains.annotations.Nullable;

/**
 * TEST ONLY - remove before release.
 * A white Palgaster that flies and climbs, to try FlyingTrait (and its rules with ClimberTrait) as a mount.
 * No spawn egg and no natural spawns: {@code /summon trikivals-creatures:flying_test}
 * <ul>
 *     <li>Ridden (saddle it): Space on the ground jumps; Space again in the air takes off; Space while flying
 *     stops flying. W flies where you look (look down to descend), S backwards, A / D sideways.</li>
 *     <li>R (climb key) facing a wall grabs it (ends the flight); Space while climbing takes off.</li>
 *     <li>Not ridden it doesn't fly on its own yet (wild flying comes with the behaviours).</li>
 * </ul>
 */
public class FlyingTestEntity extends PalgasterEntity {
    private static final TrackedData<Boolean> FLYING =
            DataTracker.registerData(FlyingTestEntity.class, TrackedDataHandlerRegistry.BOOLEAN);
    private static final TrackedData<Byte> CLIMBING =
            DataTracker.registerData(FlyingTestEntity.class, TrackedDataHandlerRegistry.BYTE);

    public static final CreatureDefinition<FlyingTestEntity> DEFINITION =
            withPalgasterPieces(CreatureDefinition.<FlyingTestEntity>builder("flying_test", FlyingTestEntity::new, SpawnGroup.CREATURE))
                    .traits(
                            FlyingTrait.<FlyingTestEntity>builder(FLYING)
                                    .flightSpeed(0.6)
                                    .momentum(0.9)
                                    .spec(),
                            ClimberTrait.<FlyingTestEntity>builder(CLIMBING)
                                    .except(BlockTags.ICE)
                                    .spec())
                    .build();

    public FlyingTestEntity(EntityType<? extends AnimalEntity> entityType, World world) {
        super(entityType, world);
    }

    // Always white, so it can't be mistaken for the other test mounts
    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason,
                                 @Nullable EntityData entityData) {
        EntityData data = super.initialize(world, difficulty, spawnReason, entityData);
        this.setCoat(PalgasterCoat.BLANCO);
        return data;
    }
}
