package com.jordi.trikivalsregionspawning.mixin;

import com.jordi.trikivalsregionspawning.region.RegionSpawns;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.entry.RegistryEntry;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.collection.Pool;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.SpawnHelper;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.SpawnSettings;
import net.minecraft.world.gen.StructureAccessor;
import net.minecraft.world.gen.chunk.ChunkGenerator;
import org.jetbrains.annotations.Nullable;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Region spawning: adds our creatures that can spawn in the chunk (by its region / subregions) to vanilla's list of
 * mobs for a spawn group and position. Vanilla uses this same method to pick what to spawn and for its final
 * "is this entry still allowed here" check, so both see our creatures. Only ongoing spawning goes through here
 * (not the one-time fill when a chunk is generated).
 */
@Mixin(SpawnHelper.class)
public abstract class SpawnHelperMixin {

    @Inject(method = "getSpawnEntries", at = @At("RETURN"), cancellable = true)
    private static void trikivals$addRegionSpawns(ServerWorld world, StructureAccessor structureAccessor,
                                                  ChunkGenerator chunkGenerator, SpawnGroup spawnGroup, BlockPos pos,
                                                  @Nullable RegistryEntry<Biome> biomeEntry,
                                                  CallbackInfoReturnable<Pool<SpawnSettings.SpawnEntry>> cir) {
        Pool<SpawnSettings.SpawnEntry> vanilla = cir.getReturnValue();
        Pool<SpawnSettings.SpawnEntry> withOurs = RegionSpawns.withRegionSpawns(vanilla, world, spawnGroup, pos);
        if (withOurs != vanilla) {
            cir.setReturnValue(withOurs);
        }
    }
}
