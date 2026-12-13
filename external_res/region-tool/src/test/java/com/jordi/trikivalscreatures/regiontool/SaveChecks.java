package com.jordi.trikivalscreatures.regiontool;

import com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog;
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
import com.jordi.trikivalscreatures.regiontool.save.Backups;
import com.jordi.trikivalscreatures.regiontool.save.DatapackWriter;
import com.jordi.trikivalscreatures.regiontool.save.WorldLock;
import com.jordi.trikivalscreatures.regiontool.save.WorldSaver;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.Dimension;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;
import com.jordi.trikivalscreatures.regiontool.world.WorldSave;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Arrays;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;
import java.util.stream.Stream;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;
import java.util.zip.ZipOutputStream;

/**
 * Step 3 checks (saving, backups, restore; no window), run from FormatChecks on a copy of the test world.
 * The tool's data folder (backups) goes to a temporary folder too.
 */
final class SaveChecks {

    private SaveChecks() {
    }

    static void run(Path testWorld, BiConsumer<String, Boolean> check) throws Exception {
        Path tmp = Files.createTempDirectory("tvc-save");
        System.setProperty("tvc.regiontool.data", tmp.resolve("appdata").toString());
        Path world = tmp.resolve("world");
        copyTree(testWorld, world);

        // other datapacks with region data (answer E): a folder pack and a zip pack
        Path oldPack = world.resolve("datapacks/old-pack");
        Files.createDirectories(oldPack.resolve("data/trikivals-creatures/region_spawns"));
        Files.writeString(oldPack.resolve("pack.mcmeta"), "{\"pack\": {\"description\": \"old\", \"min_format\": 94, \"max_format\": 94}}");
        Files.writeString(oldPack.resolve("data/trikivals-creatures/region_spawns/pejelagarto.json"),
                "{\"replace\": false, \"entries\": [{\"subregion\": \"bilbao\", \"weight\": 7}]}");
        Path zipPack = world.resolve("datapacks/zip-pack.zip");
        try (ZipOutputStream z = new ZipOutputStream(Files.newOutputStream(zipPack))) {
            z.putNextEntry(new ZipEntry("pack.mcmeta"));
            z.write("{\"pack\": {\"description\": \"zip\", \"min_format\": 94, \"max_format\": 94}}".getBytes(StandardCharsets.UTF_8));
            z.putNextEntry(new ZipEntry("data/trikivals-creatures/region_spawns/dracopez.json"));
            z.write("{\"entries\": [{\"subregion\": \"rio_ter\", \"weight\": 9}]}".getBytes(StandardCharsets.UTF_8));
            z.putNextEntry(new ZipEntry("data/other/things/keep.json"));
            z.write("{}".getBytes(StandardCharsets.UTF_8));
        }

        WorldModel m = open(world);
        m.datapackBaseline = DatapackWriter.build(m);
        String ow = Dimension.OVERWORLD, ne = Dimension.NETHER;
        RegionCatalog cat = m.catalog;
        check.accept("other datapacks' region data imported (old-pack: bilbao 7)",
                cat.get(Kind.SUBREGION, "bilbao").spawns.stream().anyMatch(r -> r.weight() == 7));

        // changes: paint 10,10 (Overworld), clear a tagged chunk, add a subregion in the Nether
        Entry mallorca = cat.get(Kind.REGION, "mallorca"), toledo = cat.get(Kind.SUBREGION, "toledo");
        long k1 = DimensionIndex.key(10, 10);
        long tagged = m.tagged(ow).get(0);
        long nk = m.indexes.get(ne).chunks.values().stream().filter(c -> WorldModel.FULL.equals(c.status()))
                .map(c -> DimensionIndex.key(c.x(), c.z())).findFirst().orElseThrow();
        WorldModel.ChunkCommand c1 = m.new ChunkCommand(ow);
        c1.change(k1, WorldModel.brushed(m.tags(ow, k1), mallorca, false));
        c1.change(tagged, ChunkTags.EMPTY);
        m.push(c1);
        WorldModel.ChunkCommand c2 = m.new ChunkCommand(ne);
        c2.change(nk, WorldModel.brushed(m.tags(ne, nk), toledo, false));
        m.push(c2);
        check.accept("3 chunks pending", m.pendingChunks() == 3);

        WorldSaver.Plan plan = WorldSaver.plan(m);
        check.accept("plan: 3 chunks, Overworld + Nether, 2 spawn files, 2 foreign files",
                plan.chunkCount() == 3 && plan.filesPerDimension().containsKey(ow) && plan.filesPerDimension().containsKey(ne)
                        && plan.spawnFiles() == 2 && plan.foreign().size() == 2);

        // the lock: while it's taken, saving is refused and nothing changes
        Path mcaOw = plan.regions().stream().filter(r -> r.dimension().equals(ow)).findFirst().orElseThrow().file();
        byte[] mcaBefore = Files.readAllBytes(mcaOw);
        boolean refused;
        try (WorldLock held = WorldLock.tryLock(world)) {
            try {
                WorldSaver.save(world, plan, s -> { });
                refused = false;
            } catch (WorldSaver.LockedException e) {
                refused = true;
            }
            check.accept("world in use is detected", held != null && WorldLock.inUse(world));
        }
        check.accept("save refused while the world is locked (nothing written)", refused && Arrays.equals(mcaBefore, Files.readAllBytes(mcaOw)));
        check.accept("lock free again", !WorldLock.inUse(world));

        // save
        Map<Integer, byte[]> rawBefore = rawChunks(mcaOw);
        int typeBefore = compression(mcaOw, 10, 10);
        Backups.Info b1 = WorldSaver.save(world, plan, s -> { });
        m.markSaved(plan.datapack());
        check.accept("saved: nothing pending, backup made", m.pendingChunks() == 0 && b1 != null && Backups.list(world).size() == 1
                && b1.files().stream().anyMatch(f -> f.endsWith(".mca")));
        WorldModel again = open(world);
        check.accept("read back from disk: 10,10 mallorca, cleared chunk empty, Nether chunk has toledo",
                "mallorca".equals(again.tags(ow, k1).region()) && again.tags(ow, tagged).isEmpty()
                        && again.tags(ne, nk).subregions().contains("toledo"));
        Map<Integer, byte[]> rawAfter = rawChunks(mcaOw);
        int changedIndex = RegionFile.index(10, 10);
        boolean same = true;
        for (Map.Entry<Integer, byte[]> e : rawBefore.entrySet()) {
            if (e.getKey() == changedIndex || e.getKey() == RegionFile.index(DimensionIndex.keyX(tagged) & 31, DimensionIndex.keyZ(tagged) & 31)) continue;
            if (!Arrays.equals(e.getValue(), rawAfter.get(e.getKey()))) same = false;
        }
        check.accept("untouched chunks are byte-identical (" + (rawBefore.size() - 2) + ")", same && rawBefore.size() == rawAfter.size());
        check.accept("compression kept", compression(mcaOw, 10, 10) == typeBefore);
        NbtCompound fullBefore = nbt(mcaBefore, mcaOw, 10, 10), fullAfter = nbt(Files.readAllBytes(mcaOw), mcaOw, 10, 10);
        fullBefore.remove(ChunkTags.ATTACHMENTS);
        fullAfter.remove(ChunkTags.ATTACHMENTS);
        check.accept("painted chunk: everything but the region data unchanged", deepEquals(fullBefore, fullAfter));

        // datapack
        Path pack = DatapackWriter.packFolder(world);
        Map<String, Object> regions = Json.obj(Json.parse(Files.readString(pack.resolve(DatapackWriter.REGIONS_FILE))));
        Map<String, Object> peje = Json.obj(Json.parse(Files.readString(pack.resolve("data/trikivals-creatures/region_spawns/pejelagarto.json"))));
        check.accept("datapack: pack.mcmeta, regions.json (replace, used only), a spawn file per creature",
                Files.exists(pack.resolve("pack.mcmeta")) && Boolean.TRUE.equals(regions.get("replace"))
                        && Json.arr(regions.get("regions")).stream().anyMatch(o -> "mallorca".equals(Json.obj(o).get("id")))
                        && Boolean.TRUE.equals(peje.get("replace")) && Files.exists(pack.resolve("data/trikivals-creatures/region_spawns/dracopez.json")));
        check.accept("moved data is in tvc-regions (bilbao 7)", Json.arr(peje.get("entries")).stream()
                .anyMatch(o -> "bilbao".equals(Json.obj(o).get("subregion")) && ((Number) Json.obj(o).get("weight")).intValue() == 7));
        boolean zipClean;
        try (ZipFile z = new ZipFile(zipPack.toFile())) {
            zipClean = z.getEntry("data/trikivals-creatures/region_spawns/dracopez.json") == null && z.getEntry("data/other/things/keep.json") != null
                    && z.getEntry("pack.mcmeta") != null;
        }
        check.accept("other packs: region files removed, the rest kept (folder + zip)",
                !Files.exists(oldPack.resolve("data/trikivals-creatures/region_spawns/pejelagarto.json")) && Files.exists(oldPack.resolve("pack.mcmeta")) && zipClean);
        check.accept("nothing left to move after saving", DatapackWriter.foreign(world).isEmpty());

        // empty spawn file for a creature without rows (answer A)
        for (Kind k : Kind.values()) for (Entry e : cat.entries(k)) e.spawns.removeIf(r -> r.creature().endsWith(":dracopez"));
        m.changed();
        Map<String, Object> draco = Json.obj(Json.parse(DatapackWriter.build(m).get("data/trikivals-creatures/region_spawns/dracopez.json")));
        check.accept("a creature without rows still gets a file (replace, no entries)",
                Boolean.TRUE.equals(draco.get("replace")) && Json.arr(draco.get("entries")).isEmpty());
        check.accept("datapack change is noticed (differs from the saved one)", !DatapackWriter.build(m).equals(m.datapackBaseline));

        // rollback: a failure after the region files are written puts everything back
        byte[] mcaSaved = Files.readAllBytes(mcaOw);
        String regionsSaved = Files.readString(pack.resolve(DatapackWriter.REGIONS_FILE));
        WorldModel.ChunkCommand c3 = m.new ChunkCommand(ow);
        c3.change(DimensionIndex.key(11, 11), WorldModel.brushed(m.tags(ow, 11, 11), mallorca, false));
        m.push(c3);
        WorldSaver.failForCheck = true;
        boolean restored;
        try {
            WorldSaver.save(world, WorldSaver.plan(m), s -> { });
            restored = false;
        } catch (WorldSaver.SaveException e) {
            restored = e.restored;
        } finally {
            WorldSaver.failForCheck = false;
        }
        check.accept("failed save is rolled back from the backup", restored && Arrays.equals(mcaSaved, Files.readAllBytes(mcaOw))
                && regionsSaved.equals(Files.readString(pack.resolve(DatapackWriter.REGIONS_FILE))));

        // backups: only the last 5 of the world are kept
        for (int i = 0; i < 6; i++) {
            WorldModel.ChunkCommand ci = m.new ChunkCommand(ow);
            ci.change(DimensionIndex.key(12 + i, 12), WorldModel.brushed(m.tags(ow, 12 + i, 12), mallorca, false));
            m.push(ci);
            WorldSaver.save(world, WorldSaver.plan(m), s -> { });
            m.markSaved(DatapackWriter.build(m));
        }
        check.accept("5 backups kept per world", Backups.list(world).size() == Backups.KEEP);

        // restore the oldest: files go back; a "restore" backup of the state before is made
        Backups.Info oldest = Backups.list(world).get(Backups.KEEP - 1);
        byte[] expected = Files.readAllBytes(oldest.dir().resolve(Backups.paths(world, oldest).stream()
                .filter(p -> p.toString().endsWith(".mca")).findFirst().map(p -> world.relativize(p).toString()).orElseThrow()));
        Path restoredMca = Backups.paths(world, oldest).stream().filter(p -> p.toString().endsWith(".mca")).findFirst().orElseThrow();
        Backups.Info before = WorldSaver.restore(world, oldest);
        check.accept("restore puts the files back and backs up the current state first",
                Arrays.equals(expected, Files.readAllBytes(restoredMca)) && "restore".equals(before.reason())
                        && Backups.list(world).stream().anyMatch(i -> i.dir().equals(before.dir())));
        check.accept("clear world backups", clear(world));

        // the game's loaded spawn entries (newer mod: "spawns" in the creature file) are the start until the first save
        Path w3 = tmp.resolve("w3");
        Files.createDirectories(w3.resolve("trikivals-creatures"));
        Files.writeString(w3.resolve(CreatureCatalog.RELATIVE_PATH), "{\"format\": 1, \"creatures\": [{\"id\": \"trikivals-creatures:pejelagarto\","
                + " \"name\": {\"en\": \"Pejelagarto\"}, \"spawn_group\": \"creature\", \"default_group\": [3, 6], \"variants\": [\"sand\"]}],"
                + " \"spawns\": {\"trikivals-creatures:pejelagarto\": [{\"region\": \"mallorca\", \"weight\": 20},"
                + " {\"subregion\": \"peje-nido\", \"weight\": 50, \"group\": [3, 6]}, {\"subregion\": \"toledo\", \"weight\": 30, \"variants\": [\"sand\"]}]}}");
        CreatureCatalog cc3 = CreatureCatalog.read(w3);
        DatapackSpawns fromGame = DatapackSpawns.forWorld(w3, cc3);
        check.accept("creature file 'spawns' read: mallorca 20, peje-nido 50 [3-6], toledo variants",
                cc3.spawnsListed && fromGame.byRegion.get("mallorca").get(0).weight() == 20
                        && fromGame.bySubregion.get("peje-nido").get(0).minGroup() == 3
                        && fromGame.bySubregion.get("toledo").get(0).variants().equals(List.of("sand")));
        Files.createDirectories(w3.resolve("datapacks/tvc-regions"));
        check.accept("after the first save (tvc-regions exists) the datapacks are read instead",
                DatapackSpawns.forWorld(w3, cc3).byRegion.isEmpty());

        deleteTree(tmp);
    }

    private static boolean clear(Path world) {
        Backups.clearWorld(world);
        return Backups.list(world).isEmpty();
    }

    static WorldModel open(Path world) throws Exception {
        WorldSave save = WorldSave.open(world);
        Map<String, DimensionIndex> idx = new LinkedHashMap<>();
        for (Dimension d : save.dimensions) idx.put(d.id(), DimensionIndex.scan(d, null));
        CreatureCatalog creatures = CreatureCatalog.read(world);
        Path lib = Files.createTempDirectory("tvc-lib").resolve("library.json");
        RegionCatalog cat = RegionCatalog.build(WorldModel.worldIds(idx.values()), WorldModel.worldCounts(idx.values()),
                DatapackRegions.read(world), DatapackSpawns.forWorld(world, creatures), creatures, lib);
        return new WorldModel(save, idx, cat, creatures);
    }

    /** Uncompressed NBT bytes of every chunk of a region file, by local index. */
    private static Map<Integer, byte[]> rawChunks(Path mca) throws Exception {
        Map<Integer, byte[]> out = new LinkedHashMap<>();
        RegionFile rf = RegionFile.open(mca);
        try (RandomAccessFile raf = new RandomAccessFile(mca.toFile(), "r")) {
            for (int i = 0; i < 1024; i++) {
                byte[] b = rf.readChunkBytes(raf, i & 31, i >> 5);
                if (b != null) out.put(i, b);
            }
        }
        return out;
    }

    private static int compression(Path mca, int cx, int cz) throws Exception {
        RegionFile rf = RegionFile.open(mca);
        try (RandomAccessFile raf = new RandomAccessFile(mca.toFile(), "r")) {
            return rf.compressionOf(raf, cx & 31, cz & 31);
        }
    }

    private static NbtCompound nbt(byte[] file, Path mcaName, int cx, int cz) throws Exception {
        Path t = Files.createTempDirectory("tvc-nbt").resolve(mcaName.getFileName());
        Files.write(t, file);
        RegionFile rf = RegionFile.open(t);
        try (RandomAccessFile raf = new RandomAccessFile(t.toFile(), "r")) {
            return NbtIO.read(new DataInputStream(new ByteArrayInputStream(rf.readChunkBytes(raf, cx & 31, cz & 31))));
        }
    }

    private static boolean deepEquals(Object a, Object b) {
        if (a instanceof Map<?, ?> x && b instanceof Map<?, ?> y) {
            if (!x.keySet().equals(y.keySet())) return false;
            for (Object k : x.keySet()) if (!deepEquals(x.get(k), y.get(k))) return false;
            return true;
        }
        if (a instanceof List<?> x && b instanceof List<?> y) {
            if (x.size() != y.size()) return false;
            for (int i = 0; i < x.size(); i++) if (!deepEquals(x.get(i), y.get(i))) return false;
            return true;
        }
        if (a instanceof byte[] x && b instanceof byte[] y) return Arrays.equals(x, y);
        if (a instanceof int[] x && b instanceof int[] y) return Arrays.equals(x, y);
        if (a instanceof long[] x && b instanceof long[] y) return Arrays.equals(x, y);
        return java.util.Objects.equals(a, b);
    }

    private static void copyTree(Path from, Path to) throws Exception {
        try (Stream<Path> s = Files.walk(from)) {
            for (Path p : s.toList()) {
                Path t = to.resolve(from.relativize(p).toString());
                if (Files.isDirectory(p)) Files.createDirectories(t);
                else Files.copy(p, t);
            }
        }
    }

    private static void deleteTree(Path p) throws Exception {
        try (Stream<Path> s = Files.walk(p)) {
            for (Path f : s.sorted(Comparator.reverseOrder()).toList()) Files.deleteIfExists(f);
        }
    }
}
