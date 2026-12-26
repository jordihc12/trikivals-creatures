package com.jordi.trikivalscreatures.regiontool.save;

import com.jordi.trikivalscreatures.regiontool.edit.WorldModel;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;

import java.io.IOException;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * Saving the tool's changes into the world (claude/region-tool.md step 3, changed by claude/region-map-file.md):
 * everything goes into one file, {@code datapacks/tvc-regions.zip}; the chunks are never touched, so the world can be
 * open in Minecraft (or be a downloaded copy of a server's world). Plan what will be written, back up, write the
 * zip, read it back, and roll back from the backup if anything goes wrong. Also restoring a backup.
 */
public final class WorldSaver {

    /** Thrown when the save failed; {@code restored} says whether the backup was put back. */
    public static final class SaveException extends IOException {
        public final boolean restored;

        SaveException(Throwable cause, boolean restored) {
            super(cause.getMessage() == null ? cause.toString() : cause.getMessage(), cause);
            this.restored = restored;
        }
    }

    /**
     * What a save will write.
     *
     * @param datapack          every file of tvc-regions.zip (path -> text)
     * @param chunkCount        changed chunks since the last save
     * @param taggedPerDimension tagged chunks per dimension after the save (dimension id -> chunks)
     * @param spawnFiles        number of creature files
     * @param foreign           region data in other datapacks, moved into the zip
     * @param oldFolder         the world has the pack folder of an older tool version (replaced by the zip)
     * @param zip               where the zip goes
     */
    public record Plan(Map<String, String> datapack, int chunkCount, Map<String, Integer> taggedPerDimension, int spawnFiles,
                       List<DatapackWriter.Foreign> foreign, boolean oldFolder, Path zip) {
    }

    /** For checks: makes the save fail after the zip is written (to test the rollback). */
    public static volatile boolean failForCheck;

    private WorldSaver() {
    }

    public static Plan plan(WorldModel m) {
        Map<String, Integer> perDim = new LinkedHashMap<>();
        for (String dim : m.dimensions()) {
            int n = 0;
            for (long key : m.tagged(dim)) {
                ChunkTags t = m.tags(dim, key);
                if (!t.isEmpty()) n++;
            }
            if (n > 0) perDim.put(dim, n);
        }
        Map<String, String> pack = DatapackWriter.build(m);
        int spawnFiles = (int) pack.keySet().stream().filter(k -> k.contains("/region_spawns/")).count();
        Path world = m.save.folder;
        return new Plan(pack, m.pendingChunks(), perDim, spawnFiles, DatapackWriter.foreign(world),
                java.nio.file.Files.isDirectory(DatapackWriter.packFolder(world)), DatapackWriter.packZip(world));
    }

    /** Saves a plan. Returns the backup made. Throws {@link SaveException}. */
    public static Backups.Info save(Path world, Plan p, Consumer<String> progress) throws IOException {
        // 1. backup of everything that will change
        progress.accept("backup");
        Backups.Writer bw = Backups.start(world, "save");
        bw.add(DatapackWriter.packZip(world));
        Path folder = DatapackWriter.packFolder(world);
        for (String f : DatapackWriter.existing(world)) bw.add(folder.resolve(f));
        for (DatapackWriter.Foreign f : p.foreign()) bw.add(f.zip() ? f.pack() : f.pack().resolve(f.entry()));
        Backups.Info backup = bw.finish();
        Backups.prune(world, backup.dir());

        // 2. write, 3. read back; any error: put the backup back
        try {
            progress.accept("datapack");
            DatapackWriter.write(world, p.datapack());
            if (failForCheck) throw new IOException("forced failure (check)");
            DatapackWriter.removeForeign(p.foreign());
            progress.accept("check");
            if (!DatapackWriter.readZip(world).equals(new java.util.TreeMap<>(p.datapack()))) {
                throw new IOException("Check after saving failed: " + DatapackWriter.ZIP + " doesn't hold what was meant to be written");
            }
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

    /**
     * Restores a backup: backs up the current state of the same files first (so a restore can be undone), then puts
     * the backup's files back. Returns the new "before restore" backup. Backups of older tool versions can hold
     * region files (.mca): those are only restored while Minecraft doesn't have the world open.
     */
    public static Backups.Info restore(Path world, Backups.Info b) throws IOException {
        boolean chunks = Backups.paths(world, b).stream().anyMatch(f -> f.getFileName().toString().endsWith(".mca")
                || f.getFileName().toString().endsWith(".mcc"));
        if (chunks && WorldLock.inUse(world)) throw new IOException("Minecraft has this world open (this backup holds region files)");
        Backups.Writer bw = Backups.start(world, "restore");
        for (Path f : Backups.paths(world, b)) bw.add(f);
        Backups.Info before = bw.finish();
        Backups.restore(world, b);
        Backups.prune(world, b.dir());
        return before;
    }
}
