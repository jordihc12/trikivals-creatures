package com.jordi.trikivalscreatures.regiontool.data;

import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The region map of a world (claude/region-map-file.md): which chunks have which region and subregions, read from
 * the world's datapacks, {@code data/trikivals-creatures/region_map/<dimension namespace>/<dimension path>.json}
 * (folder or zip packs; the tool writes them into {@code datapacks/tvc-regions.zip}):
 * <pre>
 * { "replace": true,
 *   "regions":    { "mallorca":  [[z, fromX, toX], ...] },
 *   "subregions": { "peje-nido": [[z, fromX, toX], ...] } }
 * </pre>
 * Same rules as the mod: rows are inclusive, a chunk keeps the first region it gets, subregions add up,
 * {@code "replace": true} drops what earlier packs gave that dimension. Packs are read in name order.
 * Since 2026-12-18 the chunks themselves are never changed.
 */
public final class DatapackMap {

    public static final String DIR = "data/trikivals-creatures/region_map/";

    /** Dimension id -> chunk key ({@link DimensionIndex#key}) -> tags. */
    public final Map<String, Map<Long, ChunkTags>> dimensions = new LinkedHashMap<>();
    public final List<String> warnings = new ArrayList<>();
    /** True when any pack has a region map file (even an empty one). */
    public boolean found;

    private final Map<String, Map<Long, String>> regionOf = new LinkedHashMap<>();
    private final Map<String, Map<Long, LinkedHashSet<String>>> subregionsOf = new LinkedHashMap<>();

    /** "minecraft:overworld" -> "data/trikivals-creatures/region_map/minecraft/overworld.json". */
    public static String fileFor(String dimension) {
        int c = dimension.indexOf(':');
        String ns = c < 0 ? "minecraft" : dimension.substring(0, c), path = c < 0 ? dimension : dimension.substring(c + 1);
        return DIR + ns + "/" + path + ".json";
    }

    /** "data/trikivals-creatures/region_map/minecraft/overworld.json" -> "minecraft:overworld"; null if not a map file. */
    public static String dimensionOf(String entry) {
        if (!entry.startsWith(DIR) || !entry.endsWith(".json")) return null;
        String path = entry.substring(DIR.length(), entry.length() - ".json".length());
        int slash = path.indexOf('/');
        if (slash <= 0 || slash == path.length() - 1) return null;
        return path.substring(0, slash) + ":" + path.substring(slash + 1);
    }

    public static boolean isMapFile(String entry) {
        return entry.startsWith(DIR) && entry.endsWith(".json");
    }

    public static DatapackMap read(Path world) {
        DatapackMap out = new DatapackMap();
        Path packs = world.resolve("datapacks");
        if (Files.isDirectory(packs)) {
            try (Stream<Path> s = Files.list(packs)) {
                for (Path pack : s.sorted().toList()) {
                    try {
                        if (Files.isDirectory(pack)) {
                            Path dir = pack.resolve(DIR);
                            if (!Files.isDirectory(dir)) continue;
                            try (Stream<Path> files = Files.walk(dir)) {
                                for (Path f : files.filter(Files::isRegularFile).sorted().toList()) {
                                    String rel = pack.relativize(f).toString().replace('\\', '/');
                                    if (isMapFile(rel)) out.readFile(pack.getFileName() + "/" + rel, rel, Files.readString(f, StandardCharsets.UTF_8));
                                }
                            }
                        } else if (pack.toString().endsWith(".zip")) {
                            try (ZipFile zip = new ZipFile(pack.toFile())) {
                                List<? extends ZipEntry> entries = zip.stream().filter(e -> !e.isDirectory() && isMapFile(e.getName()))
                                        .sorted((a, b) -> a.getName().compareTo(b.getName())).toList();
                                for (ZipEntry e : entries) {
                                    try (InputStream in = zip.getInputStream(e)) {
                                        out.readFile(pack.getFileName() + "/" + e.getName(), e.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
                                    }
                                }
                            }
                        }
                    } catch (IOException | RuntimeException e) {
                        out.warnings.add(pack.getFileName() + ": " + e.getMessage());
                    }
                }
            } catch (IOException e) {
                out.warnings.add("datapacks: " + e.getMessage());
            }
        }
        out.build();
        return out;
    }

    /** Reads one map file's text (for checks too). */
    void readFile(String where, String entry, String text) {
        found = true;
        String dim = dimensionOf(entry);
        if (dim == null) {
            warnings.add(where + ": a region map file must be region_map/<namespace>/<dimension>.json; skipped");
            return;
        }
        Map<String, Object> root = Json.obj(Json.parse(text));
        if (root == null) {
            warnings.add(where + ": not a JSON object");
            return;
        }
        Map<Long, String> regions = regionOf.computeIfAbsent(dim, d -> new HashMap<>());
        Map<Long, LinkedHashSet<String>> subs = subregionsOf.computeIfAbsent(dim, d -> new HashMap<>());
        if (Boolean.TRUE.equals(root.get("replace"))) {
            regions.clear();
            subs.clear();
        }
        readRows(where, Json.obj(root.get("regions")), (key, id) -> {
            String old = regions.putIfAbsent(key, id);
            if (old != null && !old.equals(id)) warnings.add(where + ": chunk " + DimensionIndex.keyX(key) + ", "
                    + DimensionIndex.keyZ(key) + " is in both region '" + old + "' and '" + id + "'; it keeps the first");
        });
        readRows(where, Json.obj(root.get("subregions")), (key, id) -> subs.computeIfAbsent(key, k -> new LinkedHashSet<>()).add(id));
    }

    private interface RowSink {
        void add(long key, String id);
    }

    private void readRows(String where, Map<String, Object> byId, RowSink sink) {
        if (byId == null) return;
        for (Map.Entry<String, Object> e : byId.entrySet()) {
            List<Object> rows = Json.arr(e.getValue());
            if (rows == null) {
                warnings.add(where + " (" + e.getKey() + "): must be a list of [z, fromX, toX] rows");
                continue;
            }
            for (Object o : rows) {
                List<Object> row = Json.arr(o);
                if (row == null || row.size() != 3 || !(row.get(0) instanceof Number z) || !(row.get(1) instanceof Number a)
                        || !(row.get(2) instanceof Number b) || a.intValue() > b.intValue()) {
                    warnings.add(where + " (" + e.getKey() + "): bad row " + o);
                    continue;
                }
                for (int x = a.intValue(); x <= b.intValue(); x++) sink.add(DimensionIndex.key(x, z.intValue()), e.getKey());
            }
        }
    }

    /** Turns the rows read into tags per chunk (the same tags share one object). */
    private void build() {
        Map<ChunkTags, ChunkTags> shared = new HashMap<>();
        for (String dim : regionOf.keySet()) {
            Map<Long, String> regions = regionOf.get(dim);
            Map<Long, LinkedHashSet<String>> subs = subregionsOf.getOrDefault(dim, Map.of());
            Map<Long, ChunkTags> chunks = new HashMap<>();
            for (Map.Entry<Long, String> r : regions.entrySet()) {
                LinkedHashSet<String> s = subs.get(r.getKey());
                chunks.put(r.getKey(), new ChunkTags(r.getValue(), s == null ? List.of() : new ArrayList<>(s)));
            }
            for (Map.Entry<Long, LinkedHashSet<String>> s : subs.entrySet()) {
                chunks.putIfAbsent(s.getKey(), new ChunkTags(null, new ArrayList<>(s.getValue())));
            }
            chunks.replaceAll((k, t) -> shared.computeIfAbsent(t, x -> x));
            if (!chunks.isEmpty()) dimensions.put(dim, chunks);
        }
    }

    /**
     * The map file text for one dimension's tags (what the tool writes): {@code "replace": true}, then each region and
     * subregion id (sorted) with its rows sorted by z, then x, neighbouring chunks merged.
     */
    public static String write(Map<Long, ChunkTags> tags) {
        Map<String, List<Long>> regions = new TreeMap<>(), subregions = new TreeMap<>();
        for (Map.Entry<Long, ChunkTags> e : tags.entrySet()) {
            ChunkTags t = e.getValue();
            if (t.region() != null) regions.computeIfAbsent(t.region(), k -> new ArrayList<>()).add(e.getKey());
            for (String s : t.subregions()) subregions.computeIfAbsent(s, k -> new ArrayList<>()).add(e.getKey());
        }
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("replace", Boolean.TRUE);
        root.put("regions", rows(regions));
        root.put("subregions", rows(subregions));
        return Json.write(root);
    }

    private static Map<String, Object> rows(Map<String, List<Long>> byId) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (Map.Entry<String, List<Long>> e : byId.entrySet()) {
            List<long[]> chunks = new ArrayList<>();
            for (long k : e.getValue()) chunks.add(new long[]{DimensionIndex.keyZ(k), DimensionIndex.keyX(k)});
            chunks.sort((a, b) -> a[0] != b[0] ? Long.compare(a[0], b[0]) : Long.compare(a[1], b[1]));
            List<Object> rows = new ArrayList<>();
            long z = 0, from = 0, to = 0;
            boolean open = false;
            for (long[] c : chunks) {
                if (open && c[0] == z && c[1] == to + 1) {
                    to = c[1];
                    continue;
                }
                if (open) rows.add(List.of(z, from, to));
                z = c[0];
                from = to = c[1];
                open = true;
            }
            if (open) rows.add(List.of(z, from, to));
            out.put(e.getKey(), rows);
        }
        return out;
    }
}
