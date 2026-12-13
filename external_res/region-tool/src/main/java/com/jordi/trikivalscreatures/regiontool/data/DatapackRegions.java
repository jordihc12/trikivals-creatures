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
 * Reads the region and subregion names from a world's datapacks
 * ({@code <world>/datapacks/<pack>/data/trikivals-creatures/regions/*.json}, folder or zip packs),
 * in the format the mod reads: {@code {"regions": [{id, name}], "subregions": [{id, name}]}}.
 * Packs are read in name order; a later pack's name for an id wins (close enough to the game's order
 * for display; {@code "replace": true} drops the names read so far).
 */
public final class DatapackRegions {

    private static final String DIR = "data/trikivals-creatures/regions/";

    public final Map<String, String> regionNames = new LinkedHashMap<>();
    public final Map<String, String> subregionNames = new LinkedHashMap<>();
    public final List<String> warnings = new ArrayList<>();

    public static DatapackRegions read(Path world) {
        DatapackRegions out = new DatapackRegions();
        Path packs = world.resolve("datapacks");
        if (!Files.isDirectory(packs)) return out;
        try (Stream<Path> s = Files.list(packs)) {
            for (Path pack : s.sorted().toList()) {
                try {
                    if (Files.isDirectory(pack)) {
                        Path dir = pack.resolve(DIR);
                        if (!Files.isDirectory(dir)) continue;
                        try (Stream<Path> files = Files.list(dir)) {
                            for (Path f : files.filter(p -> p.toString().endsWith(".json")).sorted().toList()) {
                                out.readFile(pack.getFileName() + "/" + DIR + f.getFileName(), Files.readString(f, StandardCharsets.UTF_8));
                            }
                        }
                    } else if (pack.toString().endsWith(".zip")) {
                        try (ZipFile zip = new ZipFile(pack.toFile())) {
                            List<? extends ZipEntry> entries = zip.stream()
                                    .filter(e -> e.getName().startsWith(DIR) && e.getName().endsWith(".json")).sorted((a, b) -> a.getName().compareTo(b.getName())).toList();
                            for (ZipEntry e : entries) {
                                try (InputStream in = zip.getInputStream(e)) {
                                    out.readFile(pack.getFileName() + "/" + e.getName(), new String(in.readAllBytes(), StandardCharsets.UTF_8));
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
        return out;
    }

    private void readFile(String where, String text) {
        Map<String, Object> root = Json.obj(Json.parse(text));
        if (root == null) {
            warnings.add(where + ": not a JSON object");
            return;
        }
        if (Boolean.TRUE.equals(root.get("replace"))) {
            regionNames.clear();
            subregionNames.clear();
        }
        readList(root.get("regions"), regionNames);
        readList(root.get("subregions"), subregionNames);
    }

    private static void readList(Object list, Map<String, String> into) {
        List<Object> l = Json.arr(list);
        if (l == null) return;
        for (Object o : l) {
            Map<String, Object> e = Json.obj(o);
            if (e == null) continue;
            String id = Json.str(e.get("id"));
            if (id == null) continue;
            String name = Json.str(e.get("name"));
            into.put(id, name != null ? name : id);
        }
    }
}
