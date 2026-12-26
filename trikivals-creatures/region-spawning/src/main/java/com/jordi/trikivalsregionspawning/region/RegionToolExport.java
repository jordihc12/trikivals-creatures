package com.jordi.trikivalsregionspawning.region;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalsregionspawning.TrikiValsRegionSpawning;
import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.CreatureRegistry;
import com.jordi.trikivalscreatures.entity.core.trait.variants.VariantTrait;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.fabricmc.loader.api.ModContainer;
import net.minecraft.entity.EntityType;
import net.minecraft.server.MinecraftServer;
import net.minecraft.util.WorldSavePath;

import java.io.IOException;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Writes {@code <world>/trikivals-creatures/region-tool-creatures.json} for the Region Tool (external desktop
 * program, {@code external_res/region-tool}; design: {@code claude/region-tool.md}, decisions 24 and 28).
 * <p>
 * The tool can't read Java, so the mod lists what the tool may set per region: every one of our creatures that can
 * spawn naturally (id, English/Spanish names, spawn group, default group size, variant names) plus the regions and
 * subregions the game has loaded (ids + names), and the spawn entries the game has loaded for each creature (the mod's
 * own files and every data pack merged), so the tool starts from what the game really uses. Written when the server
 * starts and after every {@code /reload}.
 * Nothing in the game reads this file.
 */
public final class RegionToolExport {
    public static final int FORMAT = 1;
    public static final String FOLDER = TrikiValsCreatures.MOD_ID;
    public static final String FILE = "region-tool-creatures.json";

    /** The spawn-file settings the tool may change for a creature in a region (see RegionSpawnEntry). */
    private static final List<String> SETTINGS = List.of("weight", "group", "variants");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();

    private RegionToolExport() {}

    /** Call once from {@link RegionSpawning#register()}. */
    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(RegionToolExport::write);
        ServerLifecycleEvents.END_DATA_PACK_RELOAD.register((server, resourceManager, success) -> {
            if (success) {
                write(server);
            }
        });
    }

    /** Writes the file for the server's world. Failures are logged, never thrown (the game doesn't need the file). */
    public static void write(MinecraftServer server) {
        Path file = server.getSavePath(WorldSavePath.ROOT).resolve(FOLDER).resolve(FILE).normalize();
        try {
            Files.createDirectories(file.getParent());
            Path temp = file.resolveSibling(FILE + ".tmp");
            Files.writeString(temp, GSON.toJson(build()), StandardCharsets.UTF_8);
            Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
            TrikiValsRegionSpawning.LOGGER.info("[Region data] Wrote {} for the Region Tool", file);
        } catch (IOException | RuntimeException e) {
            TrikiValsRegionSpawning.LOGGER.warn("[Region data] Couldn't write {} for the Region Tool: {}", file, e.toString());
        }
    }

    /** The file's content (public for tests). */
    public static JsonObject build() {
        JsonObject root = new JsonObject();
        root.addProperty("format", FORMAT);
        root.addProperty("mod_version", modVersion());
        root.addProperty("written", OffsetDateTime.now().withNano(0).toString());
        root.add("settings", strings(SETTINGS));

        JsonObject en = lang("en_us");
        JsonObject es = lang("es_es");
        JsonArray creatures = new JsonArray();
        for (EntityType<?> type : CreatureRegistry.naturalSpawners()) {
            CreatureDefinition<?> definition = CreatureRegistry.definitionOf(type);
            CreatureDefinition.SpawnRules<?> rules = definition.spawnRules();
            JsonObject creature = new JsonObject();
            creature.addProperty("id", EntityType.getId(type).toString());
            JsonObject names = new JsonObject();
            String key = type.getTranslationKey();
            String fallback = readable(EntityType.getId(type).getPath());
            names.addProperty("en", text(en, key, fallback));
            names.addProperty("es", text(es, key, text(en, key, fallback)));
            creature.add("name", names);
            creature.addProperty("spawn_group", type.getSpawnGroup().asString());
            JsonArray group = new JsonArray();
            group.add(rules.minGroup());
            group.add(rules.maxGroup());
            creature.add("default_group", group);
            List<String> variants = VariantTrait.variantNamesOf(definition);
            creature.add("variants", variants == null ? new JsonArray() : strings(variants));
            creatures.add(creature);
        }
        root.add("creatures", creatures);

        RegionList list = RegionSpawns.regionList();
        root.add("regions", infos(list.regions()));
        root.add("subregions", infos(list.subregions()));

        // creature id -> its loaded entries, in the spawn-file format (region or subregion, weight, group, variants)
        JsonObject spawns = new JsonObject();
        for (EntityType<?> type : CreatureRegistry.naturalSpawners()) {
            JsonArray entries = new JsonArray();
            for (RegionSpawnEntry e : RegionSpawns.entriesOf(type)) {
                JsonObject o = new JsonObject();
                if (e.isSubregion()) {
                    o.addProperty("subregion", e.subregion());
                } else {
                    o.addProperty("region", e.region());
                }
                o.addProperty("weight", e.weight());
                if (e.hasGroup()) {
                    JsonArray g = new JsonArray();
                    g.add(e.minGroup());
                    g.add(e.maxGroup());
                    o.add("group", g);
                }
                if (!e.variants().isEmpty()) {
                    o.add("variants", strings(e.variants()));
                }
                entries.add(o);
            }
            spawns.add(EntityType.getId(type).toString(), entries);
        }
        root.add("spawns", spawns);
        return root;
    }

    private static JsonArray infos(Map<String, RegionList.Info> map) {
        JsonArray array = new JsonArray();
        for (RegionList.Info info : map.values()) {
            JsonObject o = new JsonObject();
            o.addProperty("id", info.id());
            o.addProperty("name", info.name());
            array.add(o);
        }
        return array;
    }

    private static JsonArray strings(List<String> values) {
        JsonArray array = new JsonArray();
        values.forEach(array::add);
        return array;
    }

    /** "pejelagarto" -> "Pejelagarto", "draco_pez" -> "Draco pez" (for creatures without a lang entry). */
    private static String readable(String path) {
        String s = path.replace('_', ' ');
        return s.isEmpty() ? s : Character.toUpperCase(s.charAt(0)) + s.substring(1);
    }

    private static String text(JsonObject lang, String key, String fallback) {
        JsonElement e = lang.get(key);
        return e != null && e.isJsonPrimitive() ? e.getAsString() : fallback;
    }

    /** The mod's own lang file from its jar (servers have no language manager); empty if missing. */
    private static JsonObject lang(String code) {
        Optional<Path> path = FabricLoader.getInstance().getModContainer(TrikiValsCreatures.MOD_ID)
                .flatMap(c -> c.findPath("assets/" + TrikiValsCreatures.MOD_ID + "/lang/" + code + ".json"));
        if (path.isEmpty()) {
            return new JsonObject();
        }
        try (Reader reader = Files.newBufferedReader(path.get(), StandardCharsets.UTF_8)) {
            JsonElement e = JsonParser.parseReader(reader);
            return e.isJsonObject() ? e.getAsJsonObject() : new JsonObject();
        } catch (IOException | RuntimeException e) {
            return new JsonObject();
        }
    }

    private static String modVersion() {
        return FabricLoader.getInstance().getModContainer(TrikiValsRegionSpawning.MOD_ID)
                .map(ModContainer::getMetadata).map(m -> m.getVersion().getFriendlyString()).orElse("?");
    }
}
