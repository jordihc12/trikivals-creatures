package com.jordi.trikivalscreatures.world.region;

import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectMaps;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

/**
 * Which chunks have which region and subregions, per dimension. Read from the data packs'
 * {@code data/trikivals-creatures/region_map/<dimension namespace>/<dimension path>.json} files
 * (see {@link RegionDataLoader}); the chunks themselves are never changed.
 * <p>Immutable: a (re)load builds a new one. Records with the same data are shared, so a big area with the same
 * tags costs one map entry per chunk and nothing more.
 */
public final class RegionMap {
    public static final RegionMap EMPTY = new RegionMap(Map.of());

    private final Map<Identifier, Long2ObjectMap<ChunkRegions>> dimensions;

    RegionMap(Map<Identifier, Long2ObjectMap<ChunkRegions>> dimensions) {
        Map<Identifier, Long2ObjectMap<ChunkRegions>> copy = new HashMap<>();
        dimensions.forEach((id, chunks) -> {
            if (!chunks.isEmpty()) {
                copy.put(id, chunks); // owned by this map from now on, never changed
            }
        });
        this.dimensions = Collections.unmodifiableMap(copy);
    }

    /** Map key of a chunk, the same number as {@code ChunkPos.toLong(x, z)}. */
    static long key(int chunkX, int chunkZ) {
        return (long) chunkX & 0xFFFFFFFFL | ((long) chunkZ & 0xFFFFFFFFL) << 32;
    }

    /** Region data of a chunk; {@link ChunkRegions#EMPTY} when it has none. */
    public ChunkRegions get(Identifier dimension, int chunkX, int chunkZ) {
        Long2ObjectMap<ChunkRegions> chunks = this.dimensions.get(dimension);
        if (chunks == null) {
            return ChunkRegions.EMPTY;
        }
        ChunkRegions regions = chunks.get(key(chunkX, chunkZ));
        return regions == null ? ChunkRegions.EMPTY : regions;
    }

    /** Region data of the chunk that holds a block position. */
    public ChunkRegions at(Identifier dimension, BlockPos pos) {
        return this.get(dimension, ChunkSectionPos.getSectionCoord(pos.getX()), ChunkSectionPos.getSectionCoord(pos.getZ()));
    }

    /** The dimensions that have at least one tagged chunk. */
    public Set<Identifier> dimensions() {
        return this.dimensions.keySet();
    }

    /** Number of tagged chunks in one dimension. */
    public int chunkCount(Identifier dimension) {
        Long2ObjectMap<ChunkRegions> chunks = this.dimensions.get(dimension);
        return chunks == null ? 0 : chunks.size();
    }

    /** Number of tagged chunks in every dimension. */
    public int chunkCount() {
        int total = 0;
        for (Long2ObjectMap<ChunkRegions> chunks : this.dimensions.values()) {
            total += chunks.size();
        }
        return total;
    }

    /**
     * A copy with one chunk changed (empty data removes it). Only copies that dimension. For the game tests;
     * the mod itself never edits the map.
     */
    RegionMap with(Identifier dimension, int chunkX, int chunkZ, ChunkRegions regions) {
        Map<Identifier, Long2ObjectMap<ChunkRegions>> copy = new HashMap<>(this.dimensions);
        Long2ObjectMap<ChunkRegions> chunks = new Long2ObjectOpenHashMap<>(
                copy.getOrDefault(dimension, Long2ObjectMaps.emptyMap()));
        long key = key(chunkX, chunkZ);
        if (regions.isEmpty()) {
            chunks.remove(key);
        } else {
            chunks.put(key, regions);
        }
        copy.put(dimension, chunks);
        return new RegionMap(copy);
    }
}
