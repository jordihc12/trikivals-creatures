package com.jordi.trikivalscreatures.regiontool.data;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * Reads the creature spawn files in a world's datapacks ({@code data/<ns>/region_spawns/<creature>.json}, folder or
 * zip packs) into creature rows per region and per subregion. Packs in name order; {@code "replace": true} drops what
 * earlier packs gave for that creature (like the mod). Duplicates: the first entry counts (like the mod).
 */
public final class DatapackSpawns {

    /** Rows by region id, and by subregion id. */
    public final Map<String, List<SpawnRow>> byRegion = new LinkedHashMap<>();
    public final Map<String, List<SpawnRow>> bySubregion = new LinkedHashMap<>();
    public final List<String> warnings = new ArrayList<>();

    /**
     * The creature rows to start from when a world is opened. Until the tool has saved this world once (no
     * {@code datapacks/tvc-regions}), the entries the game itself last loaded (listed by the mod in the creature
     * file: its own example files and every data pack merged) are the truth. After that, the tool's datapack
     * ({@code tvc-regions.zip}, or the {@code tvc-regions} folder of older versions) is
     * complete (every creature, {@code "replace": true}), so the world's datapacks are read.
     */
    public static DatapackSpawns forWorld(Path world, CreatureCatalog creatures) {
        if (!creatures.spawnsListed || Files.isDirectory(world.resolve("datapacks").resolve("tvc-regions"))
                || Files.isRegularFile(world.resolve("datapacks").resolve("tvc-regions.zip"))) return read(world);
        DatapackSpawns out = new DatapackSpawns();
        for (Map.Entry<String, List<Map<String, Object>>> c : creatures.loadedSpawns.entrySet()) {
            for (Map<String, Object> e : c.getValue()) {
                SpawnRow row = SpawnRow.fromJson(e, c.getKey());
                String region = Json.str(e.get("region")), sub = Json.str(e.get("subregion"));
                if (row == null || (region == null) == (sub == null)) continue;
                List<SpawnRow> rows = (region != null ? out.byRegion : out.bySubregion).computeIfAbsent(region != null ? region : sub, k -> new ArrayList<>());
                if (rows.stream().noneMatch(r -> r.creature().equals(row.creature()))) rows.add(row);
            }
        }
        return out;
    }

    public static DatapackSpawns read(Path world) {
        DatapackSpawns out = new DatapackSpawns();
        // creature id -> its entries so far, for "replace"
        Map<String, List<Map<String, Object>>> perCreature = new LinkedHashMap<>();
        Path packs = world.resolve("datapacks");
        if (Files.isDirectory(packs)) {
            try (Stream<Path> s = Files.list(packs)) {
                for (Path pack : s.sorted().toList()) {
                    try {
                        if (Files.isDirectory(pack)) {
                            Path data = pack.resolve("data");
                            if (!Files.isDirectory(data)) continue;
                            try (Stream<Path> nss = Files.list(data)) {
                                for (Path ns : nss.filter(Files::isDirectory).sorted().toList()) {
                                    Path dir = ns.resolve("region_spawns");
                                    if (!Files.isDirectory(dir)) continue;
                                    try (Stream<Path> files = Files.list(dir)) {
                                        for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                                            String creature = ns.getFileName() + ":" + stripJson(f.getFileName().toString());
                                            out.readFile(perCreature, creature, Files.readString(f, StandardCharsets.UTF_8), pack.getFileName() + "/" + f.getFileName());
                                        }
                                    }
                                }
                            }
                        } else if (pack.toString().endsWith(".zip")) {
                            try (ZipFile zip = new ZipFile(pack.toFile())) {
                                List<? extends ZipEntry> entries = zip.stream()
                                        .filter(e -> e.getName().matches("data/[^/]+/region_spawns/[^/]+\\.json"))
                                        .sorted((a, b) -> a.getName().compareTo(b.getName())).toList();
                                for (ZipEntry e : entries) {
                                    String[] parts = e.getName().split("/");
                                    String creature = parts[1] + ":" + stripJson(parts[3]);
                                    try (InputStream in = zip.getInputStream(e)) {
                                        out.readFile(perCreature, creature, new String(in.readAllBytes(), StandardCharsets.UTF_8), pack.getFileName() + "/" + e.getName());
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
        for (Map.Entry<String, List<Map<String, Object>>> c : perCreature.entrySet()) {
            for (Map<String, Object> e : c.getValue()) {
                SpawnRow row = SpawnRow.fromJson(e, c.getKey());
                if (row == null) continue;
                String region = Json.str(e.get("region")), sub = Json.str(e.get("subregion"));
                if ((region == null) == (sub == null)) continue;
                Map<String, List<SpawnRow>> into = region != null ? out.byRegion : out.bySubregion;
                List<SpawnRow> rows = into.computeIfAbsent(region != null ? region : sub, k -> new ArrayList<>());
                if (rows.stream().noneMatch(r -> r.creature().equals(row.creature()))) rows.add(row);
            }
        }
        return out;
    }

    private static String stripJson(String name) {
        return name.substring(0, name.length() - ".json".length());
    }

    private void readFile(Map<String, List<Map<String, Object>>> perCreature, String creature, String text, String where) {
        Map<String, Object> root = Json.obj(Json.parse(text));
        if (root == null) {
            warnings.add(where + ": not a JSON object");
            return;
        }
        List<Map<String, Object>> list = perCreature.computeIfAbsent(creature, k -> new ArrayList<>());
        if (Boolean.TRUE.equals(root.get("replace"))) list.clear();
        List<Object> entries = Json.arr(root.get("entries"));
        if (entries == null) return;
        for (Object o : entries) {
            Map<String, Object> e = Json.obj(o);
            if (e != null) list.add(e);
        }
    }
}
