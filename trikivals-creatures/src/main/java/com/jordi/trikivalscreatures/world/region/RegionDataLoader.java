package com.jordi.trikivalscreatures.world.region;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.CreatureRegistry;
import com.jordi.trikivalscreatures.entity.core.trait.variants.VariantTrait;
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
import java.util.HashSet;
import java.util.LinkedHashMap;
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
 * </ul>
 * Files stack like tags: every pack's copy adds its entries, and {@code "replace": true} drops the entries of the
 * packs below it. Problems are logged as warnings ("[Region data] ...") and the bad part is skipped.
 */
public final class RegionDataLoader extends SinglePreparationResourceReloader<RegionDataLoader.Prepared> {
    public static final Identifier ID = Identifier.of(TrikiValsCreatures.MOD_ID, "region_data");

    private static final ResourceFinder REGION_FILES = ResourceFinder.json("regions");
    private static final ResourceFinder SPAWN_FILES = ResourceFinder.json("region_spawns");
    private static final Pattern ID_PATTERN = Pattern.compile("[a-z0-9_-]+");
    private static final Pattern COLOR_PATTERN = Pattern.compile("#[0-9A-Fa-f]{6}");

    public record Prepared(RegionList list, Map<EntityType<?>, List<RegionSpawnEntry>> spawns, List<String> warnings) {}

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
            return new Prepared(list, spawns, List.copyOf(COLLECTING));
        }
    }

    @Override
    protected void apply(Prepared prepared, ResourceManager manager, Profiler profiler) {
        RegionSpawns.apply(prepared.list(), prepared.spawns());
        lastWarnings = prepared.warnings();
        TrikiValsCreatures.LOGGER.info("[Region data] Loaded {} regions, {} subregions, spawn entries for {} creatures",
                prepared.list().regions().size(), prepared.list().subregions().size(), prepared.spawns().size());
        for (EntityType<?> type : CreatureRegistry.naturalSpawners()) {
            if (!prepared.spawns().containsKey(type)) {
                TrikiValsCreatures.LOGGER.info("[Region data] {} has no region spawn entries: it won't spawn naturally",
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
            String color = getString(object, "color");
            if (color == null || !COLOR_PATTERN.matcher(color).matches()) {
                warn(where + ": '" + id + "' has no colour in #RRGGBB form (only used by the editing tool)");
                color = "#808080";
            }
            out.put(id, new RegionList.Info(id, name, color));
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
        TrikiValsCreatures.LOGGER.warn("[Region data] {}", message);
        synchronized (COLLECTING) {
            COLLECTING.add(message);
        }
    }
    //endregion
}
