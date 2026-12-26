package com.jordi.trikivalsregionspawning;

import com.jordi.trikivalscreatures.entity.core.CreatureRegistry;
import com.jordi.trikivalscreatures.entity.core.SpawnVariantSource;
import com.jordi.trikivalsregionspawning.region.RegionSpawning;
import com.jordi.trikivalsregionspawning.region.RegionSpawns;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.biome.v1.ModificationPhase;
import net.minecraft.entity.EntityType;
import net.minecraft.util.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.List;

/**
 * TrikiVals Region Spawning: with this mod installed, TrikiVals creatures spawn by region / subregion (written on
 * chunks) instead of by biome, in every world. Without it they use vanilla biome spawning.
 * <p>
 * The data keeps the {@code trikivals-creatures} namespace, so the Region Tool and existing data packs work as they are.
 */
public class TrikiValsRegionSpawning implements ModInitializer {
    public static final String MOD_ID = "trikivals-region-spawning";
    public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

    @Override
    public void onInitialize() {
        // Takes our creatures out of the biome spawn lists. The creature list is read when the server applies the
        // biome changes, so it doesn't matter which of the two mods is initialized first
        BiomeModifications.create(Identifier.of(MOD_ID, "remove_biome_spawns"))
                .add(ModificationPhase.REMOVALS, BiomeSelectors.all(), context -> {
                    for (EntityType<?> type : CreatureRegistry.naturalSpawners()) {
                        context.getSpawnSettings().removeSpawnsOfEntityType(type);
                    }
                });
        SpawnVariantSource.set((type, world, pos) -> {
            RegionSpawns.Resolved resolved = RegionSpawns.resolve(type, world, pos);
            return resolved == null ? List.of() : resolved.variants();
        });
        RegionSpawning.register();
    }
}
