package com.jordi.trikivalsregionspawning.region;

import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.CreatureRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.collection.Pool;
import net.minecraft.util.collection.Weighted;
import net.minecraft.util.math.BlockPos;
import net.minecraft.registry.RegistryKey;
import net.minecraft.world.ServerWorldAccess;
import net.minecraft.world.World;
import net.minecraft.world.biome.SpawnSettings;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Natural spawning of our creatures by region / subregion (instead of biomes).
 * <ul>
 *     <li>Data: the region list, every creature's spawn entries and the region map (which chunks have which
 *     regions), loaded by {@link RegionDataLoader} (and on {@code /reload}). Replaced as a whole, so the caches below
 *     start empty after every reload.</li>
 *     <li>Weights, most specific match wins: if any of the chunk's subregions has an entry for the creature, the
 *     highest of those weights counts (ties: the first entry in the file); otherwise the chunk's region entry.
 *     {@code weight 0} = no spawning there.</li>
 *     <li>Spawning: {@code SpawnHelperMixin} adds, at the end of vanilla's list for a spawn group and position,
 *     each of our creatures with a resolved weight above 0 in that chunk; they are then drawn by weight together
 *     with the vanilla mobs. The block-level rules (SpawnRestriction) still have to pass.</li>
 * </ul>
 */
public final class RegionSpawns {

    /** What a creature gets in a chunk: the matching entry with its group size and variants filled in. */
    public record Resolved(RegionSpawnEntry entry, int weight, int minGroup, int maxGroup, List<String> variants) {}

    private record CacheKey(ChunkRegions.Key regions, SpawnGroup group) {}

    /** Everything loaded from the data files, plus caches that live as long as this data. */
    private static final class Snapshot {
        final RegionList list;
        final Map<EntityType<?>, List<RegionSpawnEntry>> spawns;
        final RegionMap map;
        final Map<CacheKey, List<Weighted<SpawnSettings.SpawnEntry>>> added = new ConcurrentHashMap<>();
        final Map<CacheKey, Map<Pool<SpawnSettings.SpawnEntry>, Pool<SpawnSettings.SpawnEntry>>> merged =
                new ConcurrentHashMap<>();

        Snapshot(RegionList list, Map<EntityType<?>, List<RegionSpawnEntry>> spawns, RegionMap map) {
            this.list = list;
            this.map = map;
            Map<EntityType<?>, List<RegionSpawnEntry>> copy = new LinkedHashMap<>();
            spawns.forEach((type, entries) -> copy.put(type, List.copyOf(entries)));
            this.spawns = Collections.unmodifiableMap(copy);
        }
    }

    // Merged lists kept per region combination; vanilla's lists are long-lived objects (one per biome / structure),
    // this cap only protects against another mod handing out a new list on every call
    private static final int MAX_MERGED_PER_KEY = 256;

    private static volatile Snapshot data = new Snapshot(RegionList.EMPTY, Map.of(), RegionMap.EMPTY);

    private RegionSpawns() {}

    /** Replaces all region data (called by the loader after a (re)load). Clears the caches. */
    public static void apply(RegionList list, Map<EntityType<?>, List<RegionSpawnEntry>> spawns, RegionMap map) {
        data = new Snapshot(list, spawns, map);
    }

    public static RegionList regionList() {
        return data.list;
    }

    public static RegionMap regionMap() {
        return data.map;
    }

    /** Region data of the chunk that holds a position, in a world (from the region map). */
    public static ChunkRegions regionsAt(World world, BlockPos pos) {
        return data.map.at(world.getRegistryKey().getValue(), pos);
    }

    /**
     * For the game tests only: changes one chunk's data in memory (empty data removes it). Never saved; the next
     * {@code /reload} or restart reloads the map from the data packs. Clears the caches.
     */
    public static synchronized void setChunkForTesting(RegistryKey<World> dimension, int chunkX, int chunkZ,
                                                       ChunkRegions regions) {
        Snapshot old = data;
        data = new Snapshot(old.list, old.spawns, old.map.with(dimension.getValue(), chunkX, chunkZ, regions));
    }

    /**
     * For the test session only: replaces one creature's entries in memory and returns the previous ones. Never
     * saved; the next {@code /reload} or restart reloads them from the data packs. Clears the caches.
     */
    public static synchronized List<RegionSpawnEntry> setEntriesForTesting(EntityType<?> type, List<RegionSpawnEntry> entries) {
        Snapshot old = data;
        Map<EntityType<?>, List<RegionSpawnEntry>> spawns = new LinkedHashMap<>(old.spawns);
        List<RegionSpawnEntry> previous = entries.isEmpty() ? spawns.remove(type) : spawns.put(type, entries);
        data = new Snapshot(old.list, spawns, old.map);
        return previous == null ? List.of() : previous;
    }

    /** The loaded entries of one creature (all data packs merged, the mod's own included); empty if none. */
    public static List<RegionSpawnEntry> entriesOf(EntityType<?> type) {
        return data.spawns.getOrDefault(type, List.of());
    }

    /** Our creatures that have a spawn file with at least one entry. */
    public static List<EntityType<?>> creaturesWithEntries() {
        return List.copyOf(data.spawns.keySet());
    }

    //region RESOLVING
    /**
     * The entry that counts for this creature in a chunk with these regions, or null when no entry matches
     * (the creature doesn't spawn there). The result can have weight 0 (an entry that blocks spawning).
     */
    public static @Nullable Resolved resolve(EntityType<?> type, ChunkRegions regions) {
        return resolve(data, type, regions);
    }

    /** Same as above, for the chunk at a position. */
    public static @Nullable Resolved resolve(EntityType<?> type, ServerWorldAccess world, BlockPos pos) {
        Snapshot snapshot = data;
        return resolve(snapshot, type, snapshot.map.at(world.toServerWorld().getRegistryKey().getValue(), pos));
    }

    /**
     * The entry that counts for a chunk: the highest-weight entry among the chunk's subregions (strictly higher, so
     * the first entry in the file wins ties); otherwise the first entry for the chunk's region; null if none matches.
     */
    static @Nullable RegionSpawnEntry matchingEntry(List<RegionSpawnEntry> entries, ChunkRegions regions) {
        RegionSpawnEntry best = null;
        for (RegionSpawnEntry entry : entries) {
            if (entry.isSubregion() && regions.hasSubregion(entry.subregion())
                    && (best == null || entry.weight() > best.weight())) {
                best = entry;
            }
        }
        if (best == null && regions.region() != null) {
            for (RegionSpawnEntry entry : entries) {
                if (!entry.isSubregion() && regions.region().equals(entry.region())) {
                    return entry;
                }
            }
        }
        return best;
    }

    private static @Nullable Resolved resolve(Snapshot snapshot, EntityType<?> type, ChunkRegions regions) {
        if (regions.isEmpty()) {
            return null;
        }
        List<RegionSpawnEntry> entries = snapshot.spawns.get(type);
        if (entries == null) {
            return null;
        }

        RegionSpawnEntry best = matchingEntry(entries, regions);
        if (best == null) {
            return null;
        }

        int min = best.minGroup();
        int max = best.maxGroup();
        if (!best.hasGroup()) {
            CreatureDefinition<?> definition = CreatureRegistry.findDefinition(type);
            CreatureDefinition.SpawnRules<?> rules = definition == null ? null : definition.spawnRules();
            min = rules == null ? 1 : rules.minGroup();
            max = rules == null ? 1 : rules.maxGroup();
        }
        return new Resolved(best, best.weight(), min, max, best.variants());
    }
    //endregion

    //region SPAWN LISTS
    /**
     * Vanilla's spawn list for a group at a position, with our creatures that can spawn in that chunk added at the
     * end. Returns {@code vanilla} itself when none of ours can (most chunks).
     */
    public static Pool<SpawnSettings.SpawnEntry> withRegionSpawns(Pool<SpawnSettings.SpawnEntry> vanilla,
                                                                  ServerWorld world, SpawnGroup group, BlockPos pos) {
        Snapshot snapshot = data;
        if (snapshot.spawns.isEmpty()) {
            return vanilla;
        }
        ChunkRegions regions = snapshot.map.at(world.getRegistryKey().getValue(), pos);
        if (regions.isEmpty()) {
            return vanilla;
        }

        CacheKey key = new CacheKey(regions.key(), group);
        List<Weighted<SpawnSettings.SpawnEntry>> ours =
                snapshot.added.computeIfAbsent(key, k -> buildAdded(snapshot, regions, group));
        if (ours.isEmpty()) {
            return vanilla;
        }

        Map<Pool<SpawnSettings.SpawnEntry>, Pool<SpawnSettings.SpawnEntry>> byVanilla =
                snapshot.merged.computeIfAbsent(key, k -> Collections.synchronizedMap(new IdentityHashMap<>()));
        synchronized (byVanilla) {
            Pool<SpawnSettings.SpawnEntry> merged = byVanilla.get(vanilla);
            if (merged == null) {
                if (byVanilla.size() >= MAX_MERGED_PER_KEY) {
                    byVanilla.clear();
                }
                List<Weighted<SpawnSettings.SpawnEntry>> all = new ArrayList<>(vanilla.getEntries());
                all.addAll(ours);
                merged = Pool.of(all);
                byVanilla.put(vanilla, merged);
            }
            return merged;
        }
    }

    private static List<Weighted<SpawnSettings.SpawnEntry>> buildAdded(Snapshot snapshot, ChunkRegions regions,
                                                                       SpawnGroup group) {
        List<Weighted<SpawnSettings.SpawnEntry>> list = new ArrayList<>();
        for (EntityType<?> type : snapshot.spawns.keySet()) {
            if (type.getSpawnGroup() != group) {
                continue;
            }
            Resolved resolved = resolve(snapshot, type, regions);
            if (resolved != null && resolved.weight() > 0) {
                list.add(new Weighted<>(new SpawnSettings.SpawnEntry(type, resolved.minGroup(), resolved.maxGroup()),
                        resolved.weight()));
            }
        }
        return List.copyOf(list);
    }
    //endregion
}
