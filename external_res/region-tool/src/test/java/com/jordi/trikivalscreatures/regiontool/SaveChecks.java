package com.jordi.trikivalscreatures.regiontool;

import com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog;
import com.jordi.trikivalscreatures.regiontool.data.DatapackMap;
import com.jordi.trikivalscreatures.regiontool.data.DatapackRegions;
import com.jordi.trikivalscreatures.regiontool.data.DatapackSpawns;
import com.jordi.trikivalscreatures.regiontool.data.Json;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Entry;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Kind;
import com.jordi.trikivalscreatures.regiontool.edit.WorldModel;
import com.jordi.trikivalscreatures.regiontool.mca.RegionFile;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtCompound;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtIO;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtList;
import com.jordi.trikivalscreatures.regiontool.save.Backups;
import com.jordi.trikivalscreatures.regiontool.save.DatapackWriter;
import com.jordi.trikivalscreatures.regiontool.save.WorldLock;
import com.jordi.trikivalscreatures.regiontool.save.WorldSaver;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.Dimension;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;
import com.jordi.trikivalscreatures.regiontool.world.WorldSave;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Saving checks (no window), since 2026-12-18 for the region map file (claude/region-map-file.md): the tool saves
 * only {@code datapacks/tvc-regions.zip}; the chunks are never written. Self-contained: builds small worlds of its own
 * (no test-world needed). The tool's data folder (backups) goes to a temporary folder too.
 * Run alone: {@code java ... SaveChecks}, or from FormatChecks.
 */
final class SaveChecks {

    private SaveChecks() {
    }

    public static void main(String[] args) throws Exception {
        int[] fails = {0};
        run(null, (name, ok) -> {
            System.out.println((ok ? "PASS  " : "FAIL  ") + name);
            if (!ok) fails[0]++;
        });
        System.out.println(fails[0] == 0 ? "ALL PASS" : fails[0] + " FAILED");
        if (fails[0] > 0) System.exit(1);
    }

    static void run(Path ignoredTestWorld, BiConsumer<String, Boolean> check) throws Exception {
        Path tmp = Files.createTempDirectory("tvc-save");
        System.setProperty("tvc.regiontool.data", tmp.resolve("appdata").toString());
        String ow = Dimension.OVERWORLD, ne = Dimension.NETHER;

        // ---- world A: tagged the old way (in the chunks), an old tvc-regions folder, other packs with region data ----
        Path world = tmp.resolve("world-a");
        Map<Long, ChunkTags> oldOw = Map.of(DimensionIndex.key(1, 1), new ChunkTags("mallorca", List.of("toledo")),
                DimensionIndex.key(2, 1), new ChunkTags("mallorca", List.of()));
        Map<Long, ChunkTags> oldNe = Map.of(DimensionIndex.key(2, 2), new ChunkTags(null, List.of("rio_ter")));
        makeWorld(world, oldOw, oldNe);
        Path oldFolder = world.resolve("datapacks/tvc-regions");
        writeFile(oldFolder.resolve("pack.mcmeta"), "{\"pack\": {\"description\": \"old\", \"min_format\": 94, \"max_format\": 94}}");
        writeFile(oldFolder.resolve(DatapackWriter.REGIONS_FILE), "{\"replace\": true, \"regions\": [{\"id\": \"mallorca\", \"name\": \"Mallorca\"}],"
                + " \"subregions\": [{\"id\": \"toledo\", \"name\": \"Toledo\"}, {\"id\": \"rio_ter\", \"name\": \"R\u00edo Ter\"}]}");
        writeFile(oldFolder.resolve("data/trikivals-creatures/region_spawns/pejelagarto.json"),
                "{\"replace\": true, \"entries\": [{\"region\": \"mallorca\", \"weight\": 20}]}");
        Path oldPack = world.resolve("datapacks/old-pack");
        writeFile(oldPack.resolve("pack.mcmeta"), "{\"pack\": {\"description\": \"old\", \"min_format\": 94, \"max_format\": 94}}");
        writeFile(oldPack.resolve("data/trikivals-creatures/region_spawns/dracopez.json"),
                "{\"replace\": false, \"entries\": [{\"subregion\": \"rio_ter\", \"weight\": 9}]}");
        Path mca = world.resolve("region/r.0.0.mca"), mcaNe = world.resolve("DIM-1/region/r.0.0.mca");
        byte[] mcaBefore = Files.readAllBytes(mca), mcaNeBefore = Files.readAllBytes(mcaNe);

        WorldModel m = open(world);
        check.accept("old chunk tags imported as unsaved changes (3 chunks, Overworld + Nether)",
                m.pendingChunks() == 3 && "mallorca".equals(m.tags(ow, 1, 1).region()) && m.tags(ne, 2, 2).subregions().contains("rio_ter"));
        check.accept("names from the old tvc-regions folder (R\u00edo Ter)", "R\u00edo Ter".equals(m.catalog.get(Kind.SUBREGION, "rio_ter").name));
        check.accept("other datapacks' rows imported (old-pack: DracoPez rio_ter 9)",
                m.catalog.get(Kind.SUBREGION, "rio_ter").spawns.stream().anyMatch(r -> r.weight() == 9));

        // paint a chunk that was never generated, and a strip that becomes one row
        Entry mallorca = m.catalog.get(Kind.REGION, "mallorca");
        WorldModel.ChunkCommand c1 = m.new ChunkCommand(ow);
        long far = DimensionIndex.key(100, -40);
        check.accept("a never generated chunk can be painted", m.paintable(ow, far) && m.indexes.get(ow).chunks.get(far) == null);
        c1.change(far, WorldModel.brushed(m.tags(ow, far), mallorca, false));
        for (int x = 3; x <= 6; x++) c1.change(DimensionIndex.key(x, 0), WorldModel.brushed(m.tags(ow, x, 0), mallorca, false));
        m.push(c1);

        WorldSaver.Plan plan = WorldSaver.plan(m);
        check.accept("plan: 8 changed chunks, 7 tagged in the Overworld + 1 in the Nether, old folder and 1 foreign file noticed",
                plan.chunkCount() == 8 && plan.taggedPerDimension().get(ow) == 7 && plan.taggedPerDimension().get(ne) == 1
                        && plan.oldFolder() && plan.foreign().size() == 1 && plan.zip().equals(DatapackWriter.packZip(world)));

        // save while the world is "open in Minecraft" (session.lock held): allowed, nothing in the chunks changes
        Backups.Info b1;
        try (WorldLock held = WorldLock.tryLock(world)) {
            check.accept("world in use is detected (lock held)", held != null && WorldLock.inUse(world));
            b1 = WorldSaver.save(world, plan, s -> { });
        }
        m.markSaved(plan.datapack());
        check.accept("saved with the world open: nothing pending, backup made", m.pendingChunks() == 0 && b1 != null && Backups.list(world).size() == 1);
        check.accept("region files untouched (Overworld and Nether byte-identical)",
                Arrays.equals(mcaBefore, Files.readAllBytes(mca)) && Arrays.equals(mcaNeBefore, Files.readAllBytes(mcaNe)));
        Map<String, String> zip = DatapackWriter.readZip(world);
        check.accept("tvc-regions.zip holds pack.mcmeta, regions.json, the spawn files and a map per dimension",
                zip.containsKey("pack.mcmeta") && zip.containsKey(DatapackWriter.REGIONS_FILE)
                        && zip.containsKey("data/trikivals-creatures/region_spawns/pejelagarto.json")
                        && zip.containsKey(DatapackMap.fileFor(ow)) && zip.containsKey(DatapackMap.fileFor(ne))
                        && zip.containsKey("data/trikivals-creatures/region_map/minecraft/overworld.json"));
        check.accept("old tvc-regions folder removed (replaced by the zip)", !Files.exists(oldFolder) && Files.isRegularFile(plan.zip()));
        check.accept("moved data: old-pack's spawn file removed, its row in the zip",
                !Files.exists(oldPack.resolve("data/trikivals-creatures/region_spawns/dracopez.json")) && Files.exists(oldPack.resolve("pack.mcmeta"))
                        && zip.get("data/trikivals-creatures/region_spawns/dracopez.json").contains("\"rio_ter\""));
        Map<String, Object> owMap = Json.obj(Json.parse(zip.get(DatapackMap.fileFor(ow))));
        List<Object> mallorcaRows = Json.arr(Json.obj(owMap.get("regions")).get("mallorca"));
        check.accept("overworld map: replace, rows merged ([0,3,6]), far chunk [-40,100,100], toledo [1,1,1]",
                Boolean.TRUE.equals(owMap.get("replace")) && rows(mallorcaRows).equals(List.of(List.of(-40L, 100L, 100L), List.of(0L, 3L, 6L), List.of(1L, 1L, 2L)))
                        && rows(Json.arr(Json.obj(owMap.get("subregions")).get("toledo"))).equals(List.of(List.of(1L, 1L, 1L))));

        // read back: tags come from the zip; the old chunk tags aren't imported again (the world has a map now)
        WorldModel again = open(world);
        check.accept("read back: tags from the zip, nothing pending, far chunk tagged",
                again.pendingChunks() == 0 && "mallorca".equals(again.tags(ow, 100, -40).region())
                        && again.tags(ow, 1, 1).subregions().contains("toledo") && again.tags(ne, 2, 2).subregions().contains("rio_ter")
                        && "mallorca".equals(again.tags(ow, 5, 0).region()));
        again.datapackBaseline = DatapackWriter.build(again);
        check.accept("nothing left to move after saving", DatapackWriter.foreign(world).isEmpty());

        // the same data saves to the same bytes (fixed entry times, sorted)
        byte[] zip1 = Files.readAllBytes(plan.zip());
        WorldSaver.save(world, WorldSaver.plan(again), s -> { });
        check.accept("saving the same data again gives the same zip", Arrays.equals(zip1, Files.readAllBytes(plan.zip())));

        // erasing a region from every chunk empties its rows; a creature without rows keeps an empty file (answer A)
        for (Kind k : Kind.values()) for (Entry e : again.catalog.entries(k)) e.spawns.removeIf(r -> r.creature().endsWith(":dracopez"));
        again.changed();
        Map<String, Object> draco = Json.obj(Json.parse(DatapackWriter.build(again).get("data/trikivals-creatures/region_spawns/dracopez.json")));
        check.accept("a creature without rows still gets a file (replace, no entries)",
                Boolean.TRUE.equals(draco.get("replace")) && Json.arr(draco.get("entries")).isEmpty());
        Map<String, String> built = DatapackWriter.build(again);
        check.accept("creature change noticed without the map, painting changes only the map",
                !DatapackWriter.withoutMap(built).equals(DatapackWriter.withoutMap(again.datapackBaseline))
                        && built.get(DatapackMap.fileFor(ow)).equals(again.datapackBaseline.get(DatapackMap.fileFor(ow))));

        // rollback: a failure after the zip is written puts it back
        WorldModel.ChunkCommand c3 = again.new ChunkCommand(ow);
        c3.change(DimensionIndex.key(7, 7), WorldModel.brushed(again.tags(ow, 7, 7), mallorca, false));
        again.push(c3);
        byte[] zipSaved = Files.readAllBytes(plan.zip());
        WorldSaver.failForCheck = true;
        boolean restored;
        try {
            WorldSaver.save(world, WorldSaver.plan(again), s -> { });
            restored = false;
        } catch (WorldSaver.SaveException e) {
            restored = e.restored;
        } finally {
            WorldSaver.failForCheck = false;
        }
        check.accept("failed save is rolled back from the backup (zip as before)", restored && Arrays.equals(zipSaved, Files.readAllBytes(plan.zip())));

        // backups: only the last 5 of the world are kept; restore puts the zip back
        for (int i = 0; i < 6; i++) {
            WorldModel.ChunkCommand ci = again.new ChunkCommand(ow);
            ci.change(DimensionIndex.key(20 + i, 20), WorldModel.brushed(again.tags(ow, 20 + i, 20), mallorca, false));
            again.push(ci);
            WorldSaver.Plan pi = WorldSaver.plan(again);
            WorldSaver.save(world, pi, s -> { });
            again.markSaved(pi.datapack());
        }
        check.accept("5 backups kept per world", Backups.list(world).size() == Backups.KEEP);
        Backups.Info oldest = Backups.list(world).get(Backups.KEEP - 1);
        byte[] expected = Files.readAllBytes(oldest.dir().resolve("datapacks/" + DatapackWriter.ZIP));
        Backups.Info before = WorldSaver.restore(world, oldest);
        check.accept("restore puts the zip back and backs up the current state first",
                Arrays.equals(expected, Files.readAllBytes(plan.zip())) && "restore".equals(before.reason()));
        Backups.clearWorld(world);
        check.accept("clear world backups", Backups.list(world).isEmpty());

        // ---- world B: the region map comes from another zip pack (e.g. written by hand); moved into tvc-regions.zip ----
        Path wb = tmp.resolve("world-b");
        makeWorld(wb, Map.of(DimensionIndex.key(0, 0), new ChunkTags("ignored", List.of())), Map.of());
        Path other = wb.resolve("datapacks/hand-made.zip");
        Files.createDirectories(other.getParent());
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(other))) {
            put(z, "pack.mcmeta", "{\"pack\": {\"description\": \"hand\", \"min_format\": 94, \"max_format\": 94}}");
            put(z, "data/trikivals-creatures/region_map/minecraft/overworld.json",
                    "{\"regions\": {\"isla\": [[3, 0, 2]], \"mar\": [[3, 2, 4], [4, 9, 3]]}, \"subregions\": {\"nido\": [[3, 1, 1]]}}");
            put(z, "data/other/things/keep.json", "{}");
        }
        DatapackMap hand = DatapackMap.read(wb);
        check.accept("map read like the mod: inclusive rows, a chunk keeps its first region, bad row reported",
                hand.found && "isla".equals(hand.dimensions.get(ow).get(DimensionIndex.key(2, 3)).region())
                        && "mar".equals(hand.dimensions.get(ow).get(DimensionIndex.key(4, 3)).region())
                        && hand.dimensions.get(ow).get(DimensionIndex.key(1, 3)).subregions().equals(List.of("nido"))
                        && hand.warnings.stream().anyMatch(w -> w.contains("both region 'isla' and 'mar'"))
                        && hand.warnings.stream().anyMatch(w -> w.contains("bad row")));
        WorldModel mb = open(wb);
        check.accept("a world with a map doesn't import chunk tags", mb.pendingChunks() == 0 && mb.tags(ow, 0, 0).isEmpty()
                && "isla".equals(mb.tags(ow, 0, 3).region()));
        WorldSaver.Plan pb = WorldSaver.plan(mb);
        WorldSaver.save(wb, pb, s -> { });
        boolean cleaned;
        try (ZipFile z = new ZipFile(other.toFile())) {
            cleaned = z.getEntry("data/trikivals-creatures/region_map/minecraft/overworld.json") == null && z.getEntry("data/other/things/keep.json") != null;
        }
        check.accept("another pack's map is moved into tvc-regions.zip (and removed there, the rest kept)", pb.foreign().size() == 1 && cleaned
                && "isla".equals(open(wb).tags(ow, 1, 3).region()));

        // ---- the game's loaded spawn entries are the start until the first save (folder or zip) ----
        Path w3 = tmp.resolve("w3");
        Files.createDirectories(w3.resolve("trikivals-creatures"));
        Files.writeString(w3.resolve(CreatureCatalog.RELATIVE_PATH), "{\"format\": 1, \"creatures\": [{\"id\": \"trikivals-creatures:pejelagarto\","
                + " \"name\": {\"en\": \"Pejelagarto\"}, \"spawn_group\": \"creature\", \"default_group\": [3, 6], \"variants\": [\"sand\"]}],"
                + " \"spawns\": {\"trikivals-creatures:pejelagarto\": [{\"region\": \"mallorca\", \"weight\": 20}]}}");
        CreatureCatalog cc3 = CreatureCatalog.read(w3);
        check.accept("creature file 'spawns' read before the first save", DatapackSpawns.forWorld(w3, cc3).byRegion.get("mallorca").get(0).weight() == 20);
        Files.createDirectories(w3.resolve("datapacks"));
        Files.write(w3.resolve("datapacks/" + DatapackWriter.ZIP), emptyZip());
        check.accept("after the first save (tvc-regions.zip exists) the datapacks are read instead", DatapackSpawns.forWorld(w3, cc3).byRegion.isEmpty());

        deleteTree(tmp);
    }

    /** Opens a world the way the window does: region map from the datapacks; old chunk tags imported when there's none. */
    static WorldModel open(Path world) throws Exception {
        WorldSave save = WorldSave.open(world);
        Map<String, DimensionIndex> idx = new LinkedHashMap<>();
        for (Dimension d : save.dimensions) idx.put(d.id(), DimensionIndex.scan(d, null));
        CreatureCatalog creatures = CreatureCatalog.read(world);
        DatapackMap map = DatapackMap.read(world);
        Map<String, Map<Long, ChunkTags>> old = map.found ? Map.of() : WorldModel.chunkTags(idx);
        List<Map<Long, ChunkTags>> all = new ArrayList<>(map.dimensions.values());
        all.addAll(old.values());
        Path lib = Files.createTempDirectory("tvc-lib").resolve("library.json");
        RegionCatalog cat = RegionCatalog.build(WorldModel.worldIds(all), WorldModel.worldCounts(map.dimensions.values()),
                DatapackRegions.read(world), DatapackSpawns.forWorld(world, creatures), creatures, lib);
        WorldModel m = new WorldModel(save, idx, map.dimensions, cat, creatures);
        m.importChanges(old);
        return m;
    }

    // ---- small worlds ----

    /** A world with level.dat, an Overworld (8 x 8 full chunks + a partly generated column) and a Nether (4 x 4). */
    static void makeWorld(Path world, Map<Long, ChunkTags> owTags, Map<Long, ChunkTags> neTags) throws Exception {
        Files.createDirectories(world);
        NbtCompound data = new NbtCompound();
        data.put("LevelName", world.getFileName().toString());
        NbtCompound root = new NbtCompound();
        root.put("Data", data);
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(Files.newOutputStream(world.resolve("level.dat"))))) {
            NbtIO.write(out, root);
        }
        writeRegion(world.resolve("region/r.0.0.mca"), 8, 8, true, owTags);
        writeRegion(world.resolve("DIM-1/region/r.0.0.mca"), 4, 4, false, neTags);
        writeFile(world.resolve(CreatureCatalog.RELATIVE_PATH), "{\"format\": 1, \"creatures\": ["
                + "{\"id\": \"trikivals-creatures:pejelagarto\", \"name\": {\"en\": \"Pejelagarto\", \"es\": \"Pejelagarto\"}, \"spawn_group\": \"creature\","
                + " \"default_group\": [3, 6], \"variants\": [\"plains\", \"sand\"]},"
                + "{\"id\": \"trikivals-creatures:dracopez\", \"name\": {\"en\": \"DracoPez\", \"es\": \"DracoPez\"}, \"spawn_group\": \"water_ambient\","
                + " \"default_group\": [1, 3], \"variants\": []}],"
                + " \"regions\": [], \"subregions\": []}");
    }

    private static void writeRegion(Path file, int w, int h, boolean partialColumn, Map<Long, ChunkTags> tags) throws Exception {
        Files.createDirectories(file.getParent());
        Map<Integer, byte[]> chunks = new LinkedHashMap<>();
        for (int z = 0; z < h; z++) {
            for (int x = 0; x < w + (partialColumn ? 1 : 0); x++) {
                NbtCompound c = new NbtCompound();
                c.put("DataVersion", 4671);
                c.put("xPos", x);
                c.put("zPos", z);
                c.put("Status", x < w ? "minecraft:full" : "minecraft:features");
                ChunkTags t = tags.get(DimensionIndex.key(x, z));
                if (t != null) {
                    NbtCompound att = new NbtCompound(), reg = new NbtCompound();
                    if (t.region() != null) reg.put("region", t.region());
                    NbtList subs = new NbtList(NbtIO.STRING);
                    subs.addAll(t.subregions());
                    reg.put("subregions", subs);
                    att.put(ChunkTags.ATTACHMENT_ID, reg);
                    c.put(ChunkTags.ATTACHMENTS, att);
                }
                ByteArrayOutputStream raw = new ByteArrayOutputStream();
                try (DataOutputStream out = new DataOutputStream(new DeflaterOutputStream(raw))) {
                    NbtIO.write(out, c);
                }
                chunks.put(RegionFile.index(x, z), raw.toByteArray());
            }
        }
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "rw")) {
            raf.setLength(0);
            raf.write(new byte[RegionFile.SECTOR * 2]);
            int sector = 2;
            for (Map.Entry<Integer, byte[]> e : chunks.entrySet()) {
                byte[] d = e.getValue();
                int len = d.length + 1, sectors = (len + 4 + RegionFile.SECTOR - 1) / RegionFile.SECTOR;
                raf.seek((long) sector * RegionFile.SECTOR);
                raf.writeInt(len);
                raf.writeByte(RegionFile.ZLIB);
                raf.write(d);
                raf.write(new byte[sectors * RegionFile.SECTOR - 4 - len]);
                raf.seek(e.getKey() * 4L);
                raf.writeInt((sector << 8) | sectors);
                raf.seek(RegionFile.SECTOR + e.getKey() * 4L);
                raf.writeInt(1);
                sector += sectors;
            }
        }
    }

    private static List<List<Long>> rows(List<Object> json) {
        List<List<Long>> out = new ArrayList<>();
        if (json == null) return out;
        for (Object o : json) {
            List<Long> r = new ArrayList<>();
            for (Object n : Json.arr(o)) r.add(((Number) n).longValue());
            out.add(r);
        }
        return out;
    }

    private static void put(ZipOutputStream z, String name, String text) throws Exception {
        z.putNextEntry(new ZipEntry(name));
        z.write(text.getBytes(StandardCharsets.UTF_8));
        z.closeEntry();
    }

    private static byte[] emptyZip() throws Exception {
        ByteArrayOutputStream b = new ByteArrayOutputStream();
        try (ZipOutputStream z = new ZipOutputStream(b)) {
            put(z, "pack.mcmeta", "{}");
        }
        return b.toByteArray();
    }

    private static void writeFile(Path f, String text) throws Exception {
        Files.createDirectories(f.getParent());
        Files.writeString(f, text, StandardCharsets.UTF_8);
    }

    private static void deleteTree(Path p) throws Exception {
        try (Stream<Path> s = Files.walk(p)) {
            for (Path f : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(f);
        }
    }
}
