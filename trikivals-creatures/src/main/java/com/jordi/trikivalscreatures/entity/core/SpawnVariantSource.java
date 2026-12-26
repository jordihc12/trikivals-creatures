package com.jordi.trikivalscreatures.entity.core;

import net.minecraft.entity.EntityType;
import net.minecraft.util.math.BlockPos;
import net.minecraft.world.ServerWorldAccess;
import org.jetbrains.annotations.Nullable;

import java.util.List;

/**
 * Lets another mod choose which variants a creature can be on a natural spawn (TrikiVals Region Spawning uses it
 * for the variants of a region). With no source, or an empty answer, the variant comes from the biome.
 */
@FunctionalInterface
public interface SpawnVariantSource {
    /** Variant names (lowercase) allowed for this creature at this position; empty for the biome rule. */
    List<String> variantsAt(EntityType<?> type, ServerWorldAccess world, BlockPos pos);

    /** Sets the source (one at a time; call it from a mod initializer). */
    static void set(SpawnVariantSource source) {
        Holder.source = source;
    }

    static @Nullable SpawnVariantSource get() {
        return Holder.source;
    }

    /** Where the current source is kept (interfaces can't have mutable fields). */
    final class Holder {
        private static volatile @Nullable SpawnVariantSource source;

        private Holder() {}
    }
}
