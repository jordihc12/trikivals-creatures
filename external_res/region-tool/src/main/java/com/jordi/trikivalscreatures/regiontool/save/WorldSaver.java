package com.jordi.trikivalscreatures.regiontool.save;

import com.jordi.trikivalscreatures.regiontool.edit.WorldModel;
import com.jordi.trikivalscreatures.regiontool.mca.RegionFile;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtCompound;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.function.Consumer;

/**
 * Saving the tool's changes into the world (claude/region-tool.md, step 3): plan what will be written, then lock the
 * world, back up, write the region files and the datapack, read the chunks back, and roll everything back from the
 * backup if anything goes wrong. Also restoring a backup.
 */
public final class WorldSaver {

    /** Thrown when Minecraft has the world open. */
    public static final class LockedException extends IOException {
        public LockedException() {
            super("The world is open in Minecraft");
        }
    }

    /** Thrown when the save failed; {@code restored} says whether the backup was put back. */
    public static final class SaveException extends IOException {
        public final boolean restored;

        SaveException(Throwable cause, boolean restored) {
            super(cause.getMessage() == null ? cause.toString() : cause.getMessage(), cause);
            this.restored = restored;
        }
    }

    /** One region file to rewrite: its dimension, path, coordinates and changed chunks (local index -> tags). */
    public record RegionChange(String dimension, Path file, int regionX, int regionZ, Map<Integer, ChunkTags> chunks) {
    }

    /** What a save will write. */
    public record Plan(List<RegionChange> regions, int chunkCount, Map<String, Integer> filesPerDimension,
                       Map<String, String> datapack, int spawnFiles, List<DatapackWriter.Foreign> foreign) {
    }

    /** For checks: makes the save fail after the region files are written (to test the rollback). */
    public static volatile boolean failForCheck;

    private WorldSaver() {
    }

    public static Plan plan(WorldModel m) {
        List<RegionChange> regions = new ArrayList<>();
        Map<String, Integer> perDim = new LinkedHashMap<>();
        int chunks = 0;
        for (Map.Entry<String, Map<Long, ChunkTags>> d : m.pendingChanges().entrySet()) {
            DimensionIndex idx = m.indexes.get(d.getKey());
            if (idx == null || d.getValue().isEmpty()) continue;
            Map<Long, Map<Integer, ChunkTags>> byRegion = new TreeMap<>();
            for (Map.Entry<Long, ChunkTags> c : d.getValue().entrySet()) {
                int x = DimensionIndex.keyX(c.getKey()), z = DimensionIndex.keyZ(c.getKey());
                long rk = DimensionIndex.key(Math.floorDiv(x, 32), Math.floorDiv(z, 32));
                byRegion.computeIfAbsent(rk, k -> new TreeMap<>()).put(RegionFile.index(x & 31, z & 31), c.getValue());
            }
            for (Map.Entry<Long, Map<Integer, ChunkTags>> r : byRegion.entrySet()) {
                Path file = idx.regionFiles.get(r.getKey());
                if (file == null) continue;
                regions.add(new RegionChange(d.getKey(), file, DimensionIndex.keyX(r.getKey()), DimensionIndex.keyZ(r.getKey()), r.getValue()));
                chunks += r.getValue().size();
                perDim.merge(d.getKey(), 1, Integer::sum);
            }
        }
        Map<String, String> pack = DatapackWriter.build(m);
        int spawnFiles = (int) pack.keySet().stream().filter(k -> k.contains("/region_spawns/")).count();
        return new Plan(regions, chunks, perDim, pack, spawnFiles, DatapackWriter.foreign(m.save.folder));
    }

    /** Saves a plan. Returns the backup made. Throws {@link LockedException} or {@link SaveException}. */
    public static Backups.Info save(Path world, Plan p, Consumer<String> progress) throws IOException {
        try (WorldLock lock = WorldLock.tryLock(world)) {
            if (lock == null) throw new LockedException();
            // 1. backup of everything that will change
            progress.accept("backup");
            Backups.Writer bw = Backups.start(world, "save");
            for (RegionChange r : p.regions()) {
                bw.add(r.file());
                for (int i : r.chunks().keySet()) bw.add(RegionWriter.externalFile(r.file(), r.regionX() * 32 + (i & 31), r.regionZ() * 32 + (i >> 5)));
            }
            Path pack = DatapackWriter.packFolder(world);
            for (String f : DatapackWriter.existing(world)) bw.add(pack.resolve(f));
            for (String f : p.datapack().keySet()) bw.add(pack.resolve(f));
            for (DatapackWriter.Foreign f : p.foreign()) bw.add(f.zip() ? f.pack() : f.pack().resolve(f.entry()));
            Backups.Info backup = bw.finish();
            Backups.prune(world, backup.dir());

            // 2. write, 3. read back; any error: put the backup back
            try {
                int n = 0;
                for (RegionChange r : p.regions()) {
                    progress.accept("region " + (++n) + "/" + p.regions().size());
                    RegionWriter.write(r.file(), r.regionX(), r.regionZ(), r.chunks());
                }
                if (failForCheck) throw new IOException("forced failure (check)");
                progress.accept("datapack");
                DatapackWriter.write(world, p.datapack());
                DatapackWriter.removeForeign(p.foreign());
                progress.accept("check");
                verify(p);
            } catch (Exception e) {
                boolean restored;
                try {
                    Backups.restore(world, backup);
                    restored = true;
                } catch (Exception again) {
                    e.addSuppressed(again);
                    restored = false;
                }
                throw new SaveException(e, restored);
            }
            return backup;
        }
    }

    /** Reads every saved chunk again and compares its region data with what was meant to be written. */
    static void verify(Plan p) throws IOException {
        for (RegionChange r : p.regions()) {
            RegionFile rf = RegionFile.open(r.file());
            try (RandomAccessFile raf = new RandomAccessFile(r.file().toFile(), "r")) {
                for (Map.Entry<Integer, ChunkTags> c : r.chunks().entrySet()) {
                    int i = c.getKey();
                    NbtCompound root = rf.readChunk(raf, i & 31, i >> 5, Set.of(ChunkTags.ATTACHMENTS));
                    ChunkTags got = ChunkTags.fromChunk(root);
                    ChunkTags want = c.getValue();
                    boolean same = java.util.Objects.equals(got.region(), want.region())
                            && new java.util.LinkedHashSet<>(got.subregions()).equals(new java.util.LinkedHashSet<>(want.subregions()));
                    if (root == null || !same) {
                        throw new IOException("Check after saving failed for chunk " + (r.regionX() * 32 + (i & 31)) + ", "
                                + (r.regionZ() * 32 + (i >> 5)) + " in " + r.file().getFileName());
                    }
                }
            }
        }
    }

    /**
     * Restores a backup: locks the world, backs up the current state of the same files first (so a restore can be
     * undone), then puts the backup's files back. Returns the new "before restore" backup.
     */
    public static Backups.Info restore(Path world, Backups.Info b) throws IOException {
        try (WorldLock lock = WorldLock.tryLock(world)) {
            if (lock == null) throw new LockedException();
            Backups.Writer bw = Backups.start(world, "restore");
            for (Path f : Backups.paths(world, b)) bw.add(f);
            Backups.Info before = bw.finish();
            Backups.restore(world, b);
            Backups.prune(world, b.dir());
            return before;
        }
    }
}
