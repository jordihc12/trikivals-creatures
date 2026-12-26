package com.jordi.trikivalsregionspawning.region;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalsregionspawning.TrikiValsRegionSpawning;
import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.CreatureRegistry;
import com.jordi.trikivalscreatures.entity.core.trait.variants.VariantTrait;
import it.unimi.dsi.fastutil.longs.Long2ObjectMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import net.minecraft.entity.EntityType;
import net.minecraft.registry.Registries;
import net.minecraft.resource.Resource;
import net.minecraft.resource.ResourceFinder;
import net.minecraft.resource.ResourceManager;
import net.minecraft.resource.SinglePreparationResourceReloader;
import net.minecraft.util.Identifier;
import net.minecraft.util.profiler.Profiler;
import org.jetbrains.annotations.Nullable;

import java.io.Reader;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.regex.Pattern;

/**
 * Loads the region data from the mod (and any datapack) when the server starts and on {@code /reload}:
 * <ul>
 *     <li>{@code data/trikivals-creatures/regions/*.json}: the region list (see {@link RegionList}).</li>
 *     <li>{@code data/<namespace>/region_spawns/<creature>.json}: where each of our creatures spawns
 *     (see {@link RegionSpawns}). The file name is the creature id, e.g. {@code trikivals-creatures:pejelagarto}.</li>
 *     <li>{@code data/trikivals-creatures/region_map/<dimension namespace>/<dimension path>.json}: which chunks
 *     have which region and subregions (see {@link RegionMap}), e.g. {@code region_map/minecraft/overworld.json}.
 *     Written by the Region Tool into the world's {@code tvc-regions.zip} data pack.</li>
 * </ul>
 * Files stack like tags: every pack's copy adds its entries, and {@code "replace": true} drops the entries of the
 * packs below it. Problems are logged as warnings ("[Region data] ...") and the bad part is skipped.
 */
public final class RegionDataLoader extends SinglePreparationResourceReloader<RegionDataLoader.Prepared> {
    public static final Identifier ID = Identifier.of(TrikiValsCreatures.MOD_ID, "region_data");

    private static final ResourceFinder REGION_FILES = ResourceFinder.json("regions");
    private static final ResourceFinder SPAWN_FILES = ResourceFinder.json("region_spawns");
    private static final ResourceFinder MAP_FILES = ResourceFinder.json("region_map");
    // A longer row is almost surely a typo (65536 chunks = about a million blocks)
    private static final int MAX_ROW_CHUNKS = 65536;
    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_-]+");

    public record Prepared(RegionList list, Map<EntityType<?>, List<RegionSpawnEntry>> spawns, RegionMap map,
                           List<String> warnings) {}

    // Warnings of the load in progress (one load at a time), then of the last finished load
    private static final List<String> COLLECTING = new ArrayList<>();
    private static volatile List<String> lastWarnings = List.of();

    /** The warnings logged by the last (re)load, in order (for tests and diagnostics). */
    public static List<String> lastWarnings() {
        return lastWarnings;
    }

    @Override
    protected Prepared prepare(ResourceManager manager, Profiler profiler) {
        synchronized (COLLECTING) {
            COLLECTING.clear();
            RegionList list = loadRegionList(manager);
            Map<EntityType<?>, List<RegionSpawnEntry>> spawns = loadSpawnFiles(manager, list);
            RegionMap map = loadRegionMap(manager, list);
            return new Prepared(list, spawns, map, List.copyOf(COLLECTING));
        }
    }

    @Override
    protected void apply(Prepared prepared, ResourceManager manager, Profiler profiler) {
        RegionSpawns.apply(prepared.list(), prepared.spawns(), prepared.map());
        lastWarnings = prepared.warnings();
        TrikiValsRegionSpawning.LOGGER.info("[Region data] Loaded {} regions, {} subregions, spawn entries for {} creatures, "
                        + "{} tagged chunks in {} dimensions",
                prepared.list().regions().size(), prepared.list().subregions().size(), prepared.spawns().size(),
                prepared.map().chunkCount(), prepared.map().dimensions().size());
        for (Identifier dimension : prepared.map().dimensions()) {
            TrikiValsRegionSpawning.LOGGER.info("[Region data]   {}: {} tagged chunks", dimension,
                    prepared.map().chunkCount(dimension));
        }
        for (EntityType<?> type : CreatureRegistry.naturalSpawners()) {
            if (!prepared.spawns().containsKey(type)) {
                TrikiValsRegionSpawning.LOGGER.info("[Region data] {} has no region spawn entries: it won't spawn naturally",
                        EntityType.getId(type));
            }
        }
    }

    //region REGION LIST
    private static RegionList loadRegionList(ResourceManager manager) {
        Map<String, RegionList.Info> regions = new LinkedHashMap<>();
        Map<String, RegionList.Info> subregions = new LinkedHashMap<>();

        // Sorted by file id so the result doesn't depend on map order
        Map<Identifier, List<Resource>> files = new TreeMap<>(REGION_FILES.findAllResources(manager));
        for (Map.Entry<Identifier, List<Resource>> file : files.entrySet()) {
            if (!file.getKey().getNamespace().equals(TrikiValsCreatures.MOD_ID)) {
                continue; // another mod's "regions" folder
            }
            Map<String, RegionList.Info> fileRegions = new LinkedHashMap<>();
            Map<String, RegionList.Info> fileSubregions = new LinkedHashMap<>();
            for (Resource resource : file.getValue()) {
                String where = file.getKey() + " (" + resource.getPackId() + ")";
                JsonObject json = readObject(resource, where);
                if (json == null) continue;
                if (getBoolean(json, "replace")) {
                    fileRegions.clear();
                    fileSubregions.clear();
                }
                readInfos(json, "regions", fileRegions, where);
                readInfos(json, "subregions", fileSubregions, where);
            }
            regions.putAll(fileRegions);
            subregions.putAll(fileSubregions);
        }

        for (String id : regions.keySet()) {
            if (subregions.containsKey(id)) {
                warn("'" + id + "' is both a region and a subregion id; ids must be unique");
            }
        }
        return new RegionList(regions, subregions);
    }

    private static void readInfos(JsonObject json, String field, Map<String, RegionList.Info> out, String where) {
        if (!json.has(field)) return;
        if (!json.get(field).isJsonArray()) {
            warn(where + ": '" + field + "' must be a list");
            return;
        }
        for (JsonElement element : json.getAsJsonArray(field)) {
            if (!element.isJsonObject()) {
                warn(where + ": every entry of '" + field + "' must be an object");
                continue;
            }
            JsonObject object = element.getAsJsonObject();
            String id = getString(object, "id");
            if (id == null || !ID_PATTERN.matcher(id).matches()) {
                warn(where + ": bad id '" + id + "' in '" + field + "' (lowercase letters, digits, _ and - only); skipped");
                continue;
            }
            String name = getString(object, "name");
            if (name == null) {
                name = id;
            }
            // An old "color" field is ignored (the Region Tool picks colours itself)
            out.put(id, new RegionList.Info(id, name));
        }
    }
    //endregion

    //region SPAWN FILES
    private static Map<EntityType<?>, List<RegionSpawnEntry>> loadSpawnFiles(ResourceManager manager, RegionList list) {
        Map<EntityType<?>, List<RegionSpawnEntry>> result = new LinkedHashMap<>();

        Map<Identifier, List<Resource>> files = new TreeMap<>(SPAWN_FILES.findAllResources(manager));
        for (Map.Entry<Identifier, List<Resource>> file : files.entrySet()) {
            Identifier creatureId = SPAWN_FILES.toResourceId(file.getKey());
            Optional<EntityType<?>> found = Registries.ENTITY_TYPE.getOptionalValue(creatureId);
            if (found.isEmpty()) {
                warn(file.getKey() + ": there is no entity '" + creatureId + "'; file skipped");
                continue;
            }
            EntityType<?> type = found.get();
            CreatureDefinition<?> definition = CreatureRegistry.findDefinition(type);
            if (definition == null) {
                warn(file.getKey() + ": '" + creatureId + "' isn't one of our creatures (only they spawn by region); file skipped");
                continue;
            }
            if (definition.spawnRules() == null) {
                warn(file.getKey() + ": '" + creatureId + "' has no spawnRules in its Java definition, so it can't spawn naturally; file skipped");
                continue;
            }
            @Nullable List<String> variantNames = VariantTrait.variantNamesOf(definition);

            List<RegionSpawnEntry> entries = new ArrayList<>();
            for (Resource resource : file.getValue()) {
                String where = file.getKey() + " (" + resource.getPackId() + ")";
                JsonObject json = readObject(resource, where);
                if (json == null) continue;
                if (getBoolean(json, "replace")) {
                    entries.clear();
                }
                if (!json.has("entries") || !json.get("entries").isJsonArray()) {
                    warn(where + ": needs an 'entries' list");
                    continue;
                }
                JsonArray array = json.getAsJsonArray("entries");
                for (int i = 0; i < array.size(); i++) {
                    RegionSpawnEntry entry = readEntry(array.get(i), where + " entry " + (i + 1), list, variantNames);
                    if (entry != null) {
                        entries.add(entry);
                    }
                }
            }

            warnDuplicates(file.getKey(), entries);
            if (!entries.isEmpty()) {
                result.put(type, entries);
            }
        }
        return result;
    }

    private static @Nullable RegionSpawnEntry readEntry(JsonElement element, String where, RegionList list,
                                                        @Nullable List<String> variantNames) {
        if (!element.isJsonObject()) {
            warn(where + ": must be an object; skipped");
            return null;
        }
        JsonObject json = element.getAsJsonObject();
        String region = getString(json, "region");
        String subregion = getString(json, "subregion");
        if ((region == null) == (subregion == null)) {
            warn(where + ": needs exactly one of 'region' or 'subregion'; skipped");
            return null;
        }
        if (region != null && !list.hasRegion(region)) {
            warn(where + ": region '" + region + "' isn't in regions.json");
        }
        if (subregion != null && !list.hasSubregion(subregion)) {
            warn(where + ": subregion '" + subregion + "' isn't in regions.json");
        }
        String label = region != null ? "region " + region : "subregion " + subregion;

        if (!isNumber(json.get("weight"))) {
            warn(where + " (" + label + "): needs a 'weight' number (0 = no spawning there); skipped");
            return null;
        }
        int weight = json.get("weight").getAsInt();
        if (weight < 0) {
            warn(where + " (" + label + "): weight can't be negative; skipped");
            return null;
        }

        int min = 0;
        int max = 0;
        if (json.has("group")) {
            JsonElement group = json.get("group");
            if (!group.isJsonArray() || group.getAsJsonArray().size() != 2
                    || !isNumber(group.getAsJsonArray().get(0)) || !isNumber(group.getAsJsonArray().get(1))) {
                warn(where + " (" + label + "): 'group' must be [min, max]; default group size used");
            } else {
                int a = group.getAsJsonArray().get(0).getAsInt();
                int b = group.getAsJsonArray().get(1).getAsInt();
                if (a < 1 || b < a) {
                    warn(where + " (" + label + "): bad group [" + a + ", " + b + "] (need 1 <= min <= max); default group size used");
                } else {
                    min = a;
                    max = b;
                }
            }
        }

        List<String> variants = new ArrayList<>();
        if (json.has("variants")) {
            JsonElement array = json.get("variants");
            if (!array.isJsonArray()) {
                warn(where + " (" + label + "): 'variants' must be a list of names; ignored");
            } else if (variantNames == null) {
                warn(where + " (" + label + "): this creature has no variants; 'variants' ignored");
            } else {
                for (JsonElement name : array.getAsJsonArray()) {
                    String variant = name.isJsonPrimitive() ? name.getAsString() : null;
                    if (variant == null || !variantNames.contains(variant)) {
                        warn(where + " (" + label + "): unknown variant '" + variant + "' (known: " + variantNames + "); skipped");
                    } else if (!variants.contains(variant)) {
                        variants.add(variant);
                    }
                }
            }
        }
        return new RegionSpawnEntry(region, subregion, weight, min, max, variants);
    }

    private static void warnDuplicates(Identifier file, List<RegionSpawnEntry> entries) {
        Set<String> seen = new HashSet<>();
        for (RegionSpawnEntry entry : entries) {
            if (!seen.add(entry.describe())) {
                warn(file + ": " + entry.describe() + " is listed more than once; the first entry counts");
            }
        }
    }
    //endregion

    //region REGION MAP
    /** One dimension's data while loading: each chunk's region and subregions. */
    private static final class DimensionBuilder {
        final Long2ObjectOpenHashMap<String> regionOf = new Long2ObjectOpenHashMap<>();
        final Long2ObjectOpenHashMap<LinkedHashSet<String>> subregionsOf = new Long2ObjectOpenHashMap<>();

        void clear() {
            this.regionOf.clear();
            this.subregionsOf.clear();
        }
    }

    private static RegionMap loadRegionMap(ResourceManager manager, RegionList list) {
        Map<Identifier, DimensionBuilder> builders = new LinkedHashMap<>();

        Map<Identifier, List<Resource>> files = new TreeMap<>(MAP_FILES.findAllResources(manager));
        for (Map.Entry<Identifier, List<Resource>> file : files.entrySet()) {
            if (!file.getKey().getNamespace().equals(TrikiValsCreatures.MOD_ID)) {
                continue; // another mod's "region_map" folder
            }
            Identifier dimension = dimensionOf(MAP_FILES.toResourceId(file.getKey()).getPath());
            if (dimension == null) {
                warn(file.getKey() + ": a region map file must be region_map/<dimension namespace>/<dimension>.json "
                        + "(e.g. region_map/minecraft/overworld.json); file skipped");
                continue;
            }
            DimensionBuilder builder = builders.computeIfAbsent(dimension, d -> new DimensionBuilder());
            for (Resource resource : file.getValue()) {
                String where = file.getKey() + " (" + resource.getPackId() + ")";
                JsonObject json = readObject(resource, where);
                if (json == null) continue;
                if (getBoolean(json, "replace")) {
                    builder.clear();
                }
                readMapEntries(json, "regions", true, builder, list, where);
                readMapEntries(json, "subregions", false, builder, list, where);
            }
        }

        // Build the final map; records with the same data are shared
        Map<ChunkRegions, ChunkRegions> shared = new HashMap<>();
        Map<Identifier, Long2ObjectMap<ChunkRegions>> dimensions = new LinkedHashMap<>();
        builders.forEach((dimension, builder) -> {
            Long2ObjectOpenHashMap<ChunkRegions> chunks = new Long2ObjectOpenHashMap<>();
            builder.regionOf.long2ObjectEntrySet().forEach(e -> {
                LinkedHashSet<String> subs = builder.subregionsOf.get(e.getLongKey());
                chunks.put(e.getLongKey(), new ChunkRegions(e.getValue(), subs == null ? List.of() : List.copyOf(subs)));
            });
            builder.subregionsOf.long2ObjectEntrySet().forEach(e -> {
                if (!chunks.containsKey(e.getLongKey())) {
                    chunks.put(e.getLongKey(), new ChunkRegions(null, List.copyOf(e.getValue())));
                }
            });
            chunks.long2ObjectEntrySet().forEach(e -> e.setValue(shared.computeIfAbsent(e.getValue(), r -> r)));
            chunks.trim();
            dimensions.put(dimension, chunks);
        });
        return new RegionMap(dimensions);
    }

    /** "minecraft/overworld" -> minecraft:overworld; null if the path isn't namespace/path. */
    private static @Nullable Identifier dimensionOf(String path) {
        int slash = path.indexOf('/');
        if (slash <= 0 || slash == path.length() - 1) {
            return null;
        }
        return Identifier.tryParse(path.substring(0, slash) + ":" + path.substring(slash + 1));
    }

    /**
     * Reads {@code "regions": { "<id>": [[z, fromX, toX], ...] }} (or "subregions"). A chunk keeps the first region
     * it gets; a second one is reported (once per pair of regions and file) and ignored.
     */
    private static void readMapEntries(JsonObject json, String field, boolean isRegion, DimensionBuilder builder,
                                       RegionList list, String where) {
        if (!json.has(field)) return;
        if (!json.get(field).isJsonObject()) {
            warn(where + ": '" + field + "' must be an object of id -> list of [z, fromX, toX] rows");
            return;
        }
        Map<String, Integer> clashes = new LinkedHashMap<>();
        for (Map.Entry<String, JsonElement> entry : json.getAsJsonObject(field).entrySet()) {
            String id = entry.getKey();
            String label = (isRegion ? "region " : "subregion ") + id;
            if (!ID_PATTERN.matcher(id).matches()) {
                warn(where + ": bad id '" + id + "' in '" + field + "' (lowercase letters, digits, _ and - only); skipped");
                continue;
            }
            if (isRegion ? !list.hasRegion(id) : !list.hasSubregion(id)) {
                warn(where + ": " + label + " isn't in regions.json (its chunks are still tagged)");
            }
            if (!entry.getValue().isJsonArray()) {
                warn(where + " (" + label + "): must be a list of [z, fromX, toX] rows; skipped");
                continue;
            }
            JsonArray rows = entry.getValue().getAsJsonArray();
            for (int i = 0; i < rows.size(); i++) {
                JsonElement row = rows.get(i);
                if (!row.isJsonArray() || row.getAsJsonArray().size() != 3
                        || !isNumber(row.getAsJsonArray().get(0)) || !isNumber(row.getAsJsonArray().get(1))
                        || !isNumber(row.getAsJsonArray().get(2))) {
                    warn(where + " (" + label + ") row " + (i + 1) + ": must be [z, fromX, toX] (three numbers); skipped");
                    continue;
                }
                int z = row.getAsJsonArray().get(0).getAsInt();
                int from = row.getAsJsonArray().get(1).getAsInt();
                int to = row.getAsJsonArray().get(2).getAsInt();
                if (from > to) {
                    warn(where + " (" + label + ") row " + (i + 1) + ": fromX " + from + " is greater than toX " + to + "; skipped");
                    continue;
                }
                if ((long) to - from + 1 > MAX_ROW_CHUNKS) {
                    warn(where + " (" + label + ") row " + (i + 1) + ": " + ((long) to - from + 1)
                            + " chunks in one row (more than " + MAX_ROW_CHUNKS + "); skipped");
                    continue;
                }
                for (int x = from; x <= to; x++) {
                    long key = RegionMap.key(x, z);
                    if (isRegion) {
                        String old = builder.regionOf.putIfAbsent(key, id);
                        if (old != null && !old.equals(id)) {
                            clashes.merge(old + "' and '" + id, 1, Integer::sum);
                        }
                    } else {
                        builder.subregionsOf.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(id);
                    }
                }
            }
        }
        clashes.forEach((pair, count) -> warn(where + ": " + count + " chunk(s) are in both region '" + pair
                + "' (a chunk has one region); they keep the first one"));
    }
    //endregion

    //region JSON HELPERS
    private static @Nullable JsonObject readObject(Resource resource, String where) {
        try (Reader reader = resource.getReader()) {
            JsonElement element = JsonParser.parseReader(reader);
            if (!element.isJsonObject()) {
                warn(where + ": must be a JSON object; file skipped");
                return null;
            }
            return element.getAsJsonObject();
        } catch (Exception e) {
            warn(where + ": can't be read (" + e.getMessage() + "); file skipped");
            return null;
        }
    }

    private static @Nullable String getString(JsonObject json, String key) {
        JsonElement element = json.get(key);
        return element != null && element.isJsonPrimitive() ? element.getAsString() : null;
    }

    private static boolean isNumber(@Nullable JsonElement element) {
        return element != null && element.isJsonPrimitive() && element.getAsJsonPrimitive().isNumber();
    }

    private static boolean getBoolean(JsonObject json, String key) {
        JsonElement element = json.get(key);
        return element != null && element.isJsonPrimitive() && element.getAsBoolean();
    }

    private static void warn(String message) {
        TrikiValsRegionSpawning.LOGGER.warn("[Region data] {}", message);
        synchronized (COLLECTING) {
            COLLECTING.add(message);
        }
    }
    //endregion
}
