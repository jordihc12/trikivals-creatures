package com.jordi.trikivalscreatures.regiontool.save;

import com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog;
import com.jordi.trikivalscreatures.regiontool.data.Json;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.SpawnRow;
import com.jordi.trikivalscreatures.regiontool.edit.WorldModel;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/**
 * The world datapack the tool owns, {@code datapacks/tvc-regions/} (claude/region-tool.md, step 3):
 * {@code pack.mcmeta}, the list of regions used on chunks, and one spawn file per creature, all with
 * {@code "replace": true} so only what's set in the tool applies (answer A). Also finds region data in other
 * datapacks, which a save moves into this one (answer E).
 */
public final class DatapackWriter {

    public static final String PACK = "tvc-regions";
    public static final String NAMESPACE = "trikivals-creatures";
    public static final String REGIONS_FILE = "data/" + NAMESPACE + "/regions/regions.json";
    /** Data pack format of Minecraft 1.21.11. */
    public static final int PACK_FORMAT = 94;

    /** Region data in another datapack: a file in a folder pack, or an entry of a .zip pack. */
    public record Foreign(Path pack, String entry, boolean zip) {
        public String label() {
            return pack.getFileName() + "/" + entry;
        }
    }

    private DatapackWriter() {
    }

    public static Path packFolder(Path world) {
        return world.resolve("datapacks").resolve(PACK);
    }

    /** Every file of the pack: path inside the pack -> text. Only regions and subregions painted on chunks count. */
    public static Map<String, String> build(WorldModel m) {
        Map<String, String> out = new TreeMap<>();
        Map<String, Object> pack = new LinkedHashMap<>();
        Map<String, Object> inner = new LinkedHashMap<>();
        inner.put("description", "TrikiVals Region Tool: regions and creature spawns of this world");
        inner.put("min_format", (long) PACK_FORMAT);
        inner.put("max_format", (long) PACK_FORMAT);
        pack.put("pack", inner);
        out.put("pack.mcmeta", Json.write(pack));

        List<RegionCatalog.Entry> used = new ArrayList<>();
        for (RegionCatalog.Kind k : RegionCatalog.Kind.values()) {
            for (RegionCatalog.Entry e : sorted(m.catalog.entries(k))) if (e.chunkCount > 0) used.add(e);
        }
        Map<String, Object> regions = new LinkedHashMap<>();
        regions.put("replace", Boolean.TRUE);
        for (RegionCatalog.Kind k : RegionCatalog.Kind.values()) {
            List<Object> list = new ArrayList<>();
            for (RegionCatalog.Entry e : used) {
                if (e.kind != k) continue;
                Map<String, Object> r = new LinkedHashMap<>();
                r.put("id", e.id);
                r.put("name", e.name == null || e.name.isBlank() ? e.id : e.name);
                list.add(r);
            }
            regions.put(k == RegionCatalog.Kind.REGION ? "regions" : "subregions", list);
        }
        out.put(REGIONS_FILE, Json.write(regions));

        // every creature gets a file (an empty one blocks the mod's example entries, answer A)
        Set<String> creatures = new LinkedHashSet<>();
        for (CreatureCatalog.Creature c : m.creatures.creatures) creatures.add(c.id());
        for (RegionCatalog.Kind k : RegionCatalog.Kind.values()) {
            for (RegionCatalog.Entry e : m.catalog.entries(k)) for (SpawnRow r : e.spawns) creatures.add(r.creature());
        }
        for (String creature : creatures) {
            List<Object> entries = new ArrayList<>();
            for (RegionCatalog.Entry e : used) {
                for (SpawnRow r : e.spawns) {
                    if (!r.creature().equals(creature)) continue;
                    Map<String, Object> en = new LinkedHashMap<>();
                    en.put(e.kind == RegionCatalog.Kind.REGION ? "region" : "subregion", e.id);
                    en.putAll(r.toJson());
                    en.remove("creature");
                    entries.add(en);
                }
            }
            Map<String, Object> f = new LinkedHashMap<>();
            f.put("replace", Boolean.TRUE);
            f.put("entries", entries);
            out.put(spawnFile(creature), Json.write(f));
        }
        return out;
    }

    /** "trikivals-creatures:pejelagarto" -> "data/trikivals-creatures/region_spawns/pejelagarto.json". */
    public static String spawnFile(String creature) {
        int c = creature.indexOf(':');
        String ns = c < 0 ? "minecraft" : creature.substring(0, c), path = c < 0 ? creature : creature.substring(c + 1);
        return "data/" + ns + "/region_spawns/" + path + ".json";
    }

    private static List<RegionCatalog.Entry> sorted(List<RegionCatalog.Entry> l) {
        List<RegionCatalog.Entry> s = new ArrayList<>(l);
        s.sort((a, b) -> a.id.compareTo(b.id));
        return s;
    }

    /** Files now in the tool's pack (paths inside the pack, "/" separated). */
    public static List<String> existing(Path world) throws IOException {
        Path dir = packFolder(world);
        List<String> out = new ArrayList<>();
        if (!Files.isDirectory(dir)) return out;
        try (Stream<Path> s = Files.walk(dir)) {
            for (Path f : s.filter(Files::isRegularFile).toList()) out.add(dir.relativize(f).toString().replace('\\', '/'));
        }
        return out;
    }

    /** Region data (region lists and spawn files) in the world's other datapacks. */
    public static List<Foreign> foreign(Path world) {
        List<Foreign> out = new ArrayList<>();
        Path packs = world.resolve("datapacks");
        if (!Files.isDirectory(packs)) return out;
        try (Stream<Path> s = Files.list(packs)) {
            for (Path pack : s.sorted().toList()) {
                if (pack.getFileName().toString().equals(PACK)) continue;
                if (Files.isDirectory(pack)) {
                    try (Stream<Path> w = Files.walk(pack)) {
                        for (Path f : w.filter(Files::isRegularFile).toList()) {
                            String rel = pack.relativize(f).toString().replace('\\', '/');
                            if (isRegionData(rel)) out.add(new Foreign(pack, rel, false));
                        }
                    }
                } else if (pack.getFileName().toString().endsWith(".zip")) {
                    try (ZipFile zip = new ZipFile(pack.toFile())) {
                        zip.stream().map(ZipEntry::getName).filter(DatapackWriter::isRegionData).sorted()
                                .forEach(n -> out.add(new Foreign(pack, n, true)));
                    }
                }
            }
        } catch (IOException e) {
            System.err.println("[datapack] " + e.getMessage());
        }
        return out;
    }

    /** The files the mod reads as region data: {@code data/trikivals-creatures/regions/*.json}, {@code data/<ns>/region_spawns/*.json}. */
    static boolean isRegionData(String rel) {
        return rel.matches("data/" + NAMESPACE + "/regions/[^/]+\\.json") || rel.matches("data/[^/]+/region_spawns/[^/]+\\.json");
    }

    /** Writes the pack: new/changed files, and removes files of an earlier save that aren't needed any more. */
    public static void write(Path world, Map<String, String> files) throws IOException {
        Path dir = packFolder(world);
        for (Map.Entry<String, String> e : files.entrySet()) {
            Path f = dir.resolve(e.getKey());
            Files.createDirectories(f.getParent());
            Path tmp = f.resolveSibling(f.getFileName() + ".tvc-tmp");
            Files.writeString(tmp, e.getValue(), java.nio.charset.StandardCharsets.UTF_8);
            Backups.move(tmp, f);
        }
        for (String old : existing(world)) if (!files.containsKey(old)) Files.deleteIfExists(dir.resolve(old));
    }

    /** Removes moved region data from the other packs: deletes the files, or rewrites a .zip without those entries. */
    public static void removeForeign(List<Foreign> foreign) throws IOException {
        Map<Path, Set<String>> zips = new LinkedHashMap<>();
        for (Foreign f : foreign) {
            if (f.zip()) zips.computeIfAbsent(f.pack(), p -> new LinkedHashSet<>()).add(f.entry());
            else Files.deleteIfExists(f.pack().resolve(f.entry()));
        }
        for (Map.Entry<Path, Set<String>> z : zips.entrySet()) {
            Path zip = z.getKey(), tmp = zip.resolveSibling(zip.getFileName() + ".tvc-tmp");
            try (ZipFile in = new ZipFile(zip.toFile());
                 java.util.zip.ZipOutputStream out = new java.util.zip.ZipOutputStream(Files.newOutputStream(tmp))) {
                for (ZipEntry e : in.stream().toList()) {
                    if (z.getValue().contains(e.getName())) continue;
                    out.putNextEntry(new ZipEntry(e.getName()));
                    if (!e.isDirectory()) {
                        try (InputStream is = in.getInputStream(e)) {
                            is.transferTo(out);
                        }
                    }
                    out.closeEntry();
                }
            }
            Backups.move(tmp, zip);
        }
    }
}
