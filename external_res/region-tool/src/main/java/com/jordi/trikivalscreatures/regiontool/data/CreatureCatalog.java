package com.jordi.trikivalscreatures.regiontool.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * The creatures the tool can set per region, read from the file the mod writes into the world when it loads:
 * {@code <world>/trikivals-creatures/region-tool-creatures.json} (mod class RegionToolExport, format 1).
 * Also carries the regions/subregions the game had loaded (ids + names), used for names.
 */
public final class CreatureCatalog {

    public static final String RELATIVE_PATH = "trikivals-creatures/region-tool-creatures.json";

    /** One creature. {@code spawnGroup} is the game's name ("creature", "water_ambient"...). */
    public record Creature(String id, String nameEn, String nameEs, String spawnGroup, int defaultMin, int defaultMax,
                           List<String> variants) {
        public String name(String language) {
            return "en".equals(language) ? nameEn : nameEs;
        }
    }

    public final List<Creature> creatures;
    public final Map<String, String> regionNames;
    public final Map<String, String> subregionNames;
    /** False when the world has no file yet (never opened with the mod, or an old mod version). */
    public final boolean present;
    public final String problem;
    /** True when the file lists the spawn entries the game has loaded ("spawns"; newer mod versions). */
    public boolean spawnsListed;
    /** Those entries: creature id -> entries in the spawn-file format (region or subregion, weight, group, variants). */
    public final Map<String, List<Map<String, Object>>> loadedSpawns = new LinkedHashMap<>();
    /** The mod version that wrote the file ("mod_version"), or null. */
    public final String modVersion;

    private CreatureCatalog(List<Creature> creatures, Map<String, String> regions, Map<String, String> subregions,
                            boolean present, String problem, String modVersion) {
        this.modVersion = modVersion;
        this.creatures = Collections.unmodifiableList(creatures);
        this.regionNames = regions;
        this.subregionNames = subregions;
        this.present = present;
        this.problem = problem;
    }

    public static CreatureCatalog empty() {
        return new CreatureCatalog(List.of(), Map.of(), Map.of(), false, null, null);
    }

    public Creature byId(String id) {
        for (Creature c : creatures) if (c.id().equals(id)) return c;
        return null;
    }

    public static CreatureCatalog read(Path world) {
        Path f = world.resolve(RELATIVE_PATH);
        if (!Files.isRegularFile(f)) return empty();
        try {
            Map<String, Object> root = Json.obj(Json.parse(Files.readString(f, StandardCharsets.UTF_8)));
            if (root == null) throw new IllegalArgumentException("not a JSON object");
            List<Creature> list = new ArrayList<>();
            List<Object> creatures = Json.arr(root.get("creatures"));
            if (creatures != null) {
                for (Object o : creatures) {
                    Map<String, Object> c = Json.obj(o);
                    if (c == null || Json.str(c.get("id")) == null) continue;
                    String id = Json.str(c.get("id"));
                    Map<String, Object> names = Json.obj(c.get("name"));
                    String path = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
                    String en = names != null && Json.str(names.get("en")) != null ? Json.str(names.get("en")) : path;
                    String es = names != null && Json.str(names.get("es")) != null ? Json.str(names.get("es")) : en;
                    int min = 1, max = 1;
                    List<Object> g = Json.arr(c.get("default_group"));
                    if (g != null && g.size() == 2 && g.get(0) instanceof Number a && g.get(1) instanceof Number b) {
                        min = a.intValue();
                        max = b.intValue();
                    }
                    List<String> variants = new ArrayList<>();
                    List<Object> v = Json.arr(c.get("variants"));
                    if (v != null) for (Object x : v) if (x instanceof String s) variants.add(s);
                    String group = Json.str(c.get("spawn_group"));
                    list.add(new Creature(id, en, es, group == null ? "creature" : group, min, max, List.copyOf(variants)));
                }
            }
            CreatureCatalog out = new CreatureCatalog(list, names(root.get("regions")), names(root.get("subregions")), true, null,
                    Json.str(root.get("mod_version")));
            Map<String, Object> spawns = Json.obj(root.get("spawns"));
            out.spawnsListed = spawns != null;
            if (spawns != null) {
                for (Map.Entry<String, Object> e : spawns.entrySet()) {
                    List<Map<String, Object>> entries = new ArrayList<>();
                    List<Object> l = Json.arr(e.getValue());
                    if (l != null) for (Object o : l) if (Json.obj(o) != null) entries.add(Json.obj(o));
                    out.loadedSpawns.put(e.getKey(), entries);
                }
            }
            return out;
        } catch (IOException | RuntimeException e) {
            return new CreatureCatalog(List.of(), Map.of(), Map.of(), false, e.getMessage(), null);
        }
    }

    private static Map<String, String> names(Object list) {
        Map<String, String> out = new LinkedHashMap<>();
        List<Object> l = Json.arr(list);
        if (l == null) return out;
        for (Object o : l) {
            Map<String, Object> e = Json.obj(o);
            if (e == null || Json.str(e.get("id")) == null) continue;
            String name = Json.str(e.get("name"));
            out.put(Json.str(e.get("id")), name == null ? Json.str(e.get("id")) : name);
        }
        return out;
    }
}
