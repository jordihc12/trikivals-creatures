package com.jordi.trikivalscreatures.entity.debug;

import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.trait.ClimberTrait;
import com.jordi.trikivalscreatures.entity.palgaster.PalgasterCoat;
import com.jordi.trikivalscreatures.entity.palgaster.PalgasterEntity;
import net.minecraft.entity.EntityData;
import net.minecraft.entity.SpawnReason;
import net.minecraft.world.LocalDifficulty;
import net.minecraft.world.ServerWorldAccess;
import org.jetbrains.annotations.Nullable;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.ai.pathing.SpiderNavigation;
import net.minecraft.entity.data.DataTracker;
import net.minecraft.entity.data.TrackedData;
import net.minecraft.entity.data.TrackedDataHandlerRegistry;
import net.minecraft.entity.passive.AnimalEntity;
import net.minecraft.registry.tag.BlockTags;
import net.minecraft.world.World;

/**
 * TEST ONLY - remove before release.
 * A black Palgaster (same model, saddle and riding: ModAnimalCreature + MountTrait) that climbs walls, to try ClimberTrait as a mount.
 * No spawn egg and no natural spawns: {@code /summon trikivals-creatures:climbing_test}
 * <ul>
 *     <li>Climbs any block except ice (to test the blacklist).</li>
 *     <li>AI: climbs walls it walks into (lure it with a golden carrot, like the Palgaster).</li>
 *     <li>Ridden (saddle it): R (climb key) facing a wall grabs it (Climbing effect on the rider), R again lets go.
 *     Space still jumps, so you can jump at a wall and grab it in the air.
 *     W + look up = up, W + look down = down, S = the opposite, A / D = sideways, no key = cling.</li>
 * </ul>
 */
public class ClimbingTestEntity extends PalgasterEntity {
    private static final TrackedData<Byte> CLIMBING =
            DataTracker.registerData(ClimbingTestEntity.class, TrackedDataHandlerRegistry.BYTE);

    public static final CreatureDefinition<ClimbingTestEntity> DEFINITION =
            withPalgasterPieces(CreatureDefinition.<ClimbingTestEntity>builder("climbing_test", ClimbingTestEntity::new, SpawnGroup.CREATURE))
                    .navigation(SpiderNavigation::new)
                    .trait(ClimberTrait.<ClimbingTestEntity>builder(CLIMBING)
                            .except(BlockTags.ICE)
                            .spec())
                    .build();

    public ClimbingTestEntity(EntityType<? extends AnimalEntity> entityType, World world) {
        super(entityType, world);
    }

    // Always black, so it can't be mistaken for the other test mounts
    @Override
    public EntityData initialize(ServerWorldAccess world, LocalDifficulty difficulty, SpawnReason spawnReason,
                                 @Nullable EntityData entityData) {
        EntityData data = super.initialize(world, difficulty, spawnReason, entityData);
        this.setCoat(PalgasterCoat.NEGRO);
        return data;
    }
}
