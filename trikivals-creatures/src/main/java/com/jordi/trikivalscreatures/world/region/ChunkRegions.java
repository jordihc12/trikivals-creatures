package com.jordi.trikivalscreatures.world.region;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Region data of one chunk: at most one region and any number of subregions (lowercase ids from regions.json).
 * A subregion is only a label: it is not tied to a region and the same one can be used inside several regions.
 * <p>Since 2026-12-18 it isn't saved in the chunk any more: it comes from the region map files of the data packs
 * (see {@link RegionMap}), written by the Region Tool.
 */
public record ChunkRegions(@Nullable String region, List<String> subregions) {

    public static final ChunkRegions EMPTY = new ChunkRegions(null, List.of());

    public ChunkRegions {
        if (region != null && region.isEmpty()) {
            region = null;
        }
        // No duplicates, order kept (the order has no meaning for spawning)
        subregions = List.copyOf(new LinkedHashSet<>(subregions));
    }

    public boolean isEmpty() {
        return this.region == null && this.subregions.isEmpty();
    }

    public boolean hasSubregion(String id) {
        return this.subregions.contains(id);
    }

    public ChunkRegions withRegion(@Nullable String newRegion) {
        return new ChunkRegions(newRegion, this.subregions);
    }

    public ChunkRegions withSubregion(String id) {
        List<String> list = new ArrayList<>(this.subregions);
        list.add(id);
        return new ChunkRegions(this.region, list);
    }

    public ChunkRegions withoutSubregion(String id) {
        List<String> list = new ArrayList<>(this.subregions);
        list.remove(id);
        return new ChunkRegions(this.region, list);
    }

    /** Same region and the same set of subregions, whatever their order (used as a cache key). */
    public Key key() {
        return new Key(this.region, Set.copyOf(this.subregions));
    }

    public record Key(@Nullable String region, Set<String> subregions) {}
}
