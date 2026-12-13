package com.jordi.trikivalscreatures.regiontool.world;

import com.jordi.trikivalscreatures.regiontool.mca.RegionFile;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtCompound;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.IntConsumer;
import java.util.stream.Stream;

/**
 * What the tool knows about every generated chunk of one dimension, from a scan that reads only the
 * small root tags (status, times, region data), not the terrain.
 */
public final class DimensionIndex {

    /**
     * Summary of one chunk. {@code x}/{@code z}: its place in the region file; {@code dataX}/{@code dataZ}:
     * the position stored in the chunk itself (xPos/zPos; the same unless the file was moved by hand).
     */
    public record ChunkInfo(int x, int z, int dataX, int dataZ, String status, ChunkTags tags, long inhabitedTime, long lastUpdate, int dataVersion) {
    }

    private static final Set<String> KEEP = Set.of(ChunkTags.ATTACHMENTS, "Status", "InhabitedTime", "LastUpdate", "DataVersion", "xPos", "zPos");

    public final Dimension dimension;
    /** Region files present, by key of their region coordinates. */
    public final Map<Long, Path> regionFiles = new HashMap<>();
    /** Every generated chunk, by chunk key. */
    public final Map<Long, ChunkInfo> chunks = new HashMap<>();
    /** Chunks that couldn't be read (corrupt), by chunk key, with the reason. */
    public final Map<Long, String> unreadable = new HashMap<>();

    public DimensionIndex(Dimension dimension) {
        this.dimension = dimension;
    }

    public static long key(int x, int z) {
        return ((long) x << 32) | (z & 0xFFFFFFFFL);
    }

    public static int keyX(long key) {
        return (int) (key >> 32);
    }

    public static int keyZ(long key) {
        return (int) key;
    }

    public ChunkInfo chunk(int x, int z) {
        return chunks.get(key(x, z));
    }

    public ChunkTags tagsAt(int x, int z) {
        ChunkInfo c = chunks.get(key(x, z));
        return c == null ? ChunkTags.EMPTY : c.tags();
    }

    /** Lists the region files of the dimension (sorted), without reading them. */
    public static List<Path> listRegionFiles(Dimension dim) throws IOException {
        if (!Files.isDirectory(dim.regionDir())) return List.of();
        try (Stream<Path> s = Files.list(dim.regionDir())) {
            return s.filter(p -> RegionFile.coordsOf(p.getFileName().toString()) != null).sorted().toList();
        }
    }

    /**
     * Scans every region file of {@code dim}. {@code progress} receives the number of region files done.
     * Thread: call off the UI thread.
     */
    public static DimensionIndex scan(Dimension dim, IntConsumer progress) throws IOException {
        DimensionIndex idx = new DimensionIndex(dim);
        List<Path> files = listRegionFiles(dim);
        int done = 0;
        for (Path f : files) {
            int[] rc = RegionFile.coordsOf(f.getFileName().toString());
            idx.regionFiles.put(key(rc[0], rc[1]), f);
            RegionFile rf = RegionFile.open(f);
            try (RandomAccessFile raf = new RandomAccessFile(f.toFile(), "r")) {
                for (int lz = 0; lz < 32; lz++) {
                    for (int lx = 0; lx < 32; lx++) {
                        if (!rf.hasChunk(lx, lz)) continue;
                        int cx = rc[0] * 32 + lx, cz = rc[1] * 32 + lz;
                        try {
                            NbtCompound c = rf.readChunk(raf, lx, lz, KEEP);
                            if (c == null) continue;
                            idx.chunks.put(key(cx, cz), new ChunkInfo(cx, cz, c.getInt("xPos", cx), c.getInt("zPos", cz), c.getString("Status"), ChunkTags.fromChunk(c),
                                    c.getLong("InhabitedTime", 0), c.getLong("LastUpdate", 0), c.getInt("DataVersion", 0)));
                        } catch (IOException | RuntimeException e) {
                            idx.unreadable.put(key(cx, cz), String.valueOf(e.getMessage()));
                        }
                    }
                }
            }
            if (progress != null) progress.accept(++done);
        }
        return idx;
    }

    /** Number of chunks per region id (region map) and per subregion id (subregion map). */
    public void countUsage(Map<String, Integer> regions, Map<String, Integer> subregions) {
        for (ChunkInfo c : chunks.values()) {
            if (c.tags().region() != null) regions.merge(c.tags().region(), 1, Integer::sum);
            for (String s : c.tags().subregions()) subregions.merge(s, 1, Integer::sum);
        }
    }

    /** Chunks sorted by z then x, for stable lists. */
    public List<ChunkInfo> sortedChunks() {
        List<ChunkInfo> l = new ArrayList<>(chunks.values());
        l.sort((a, b) -> a.z() != b.z() ? Integer.compare(a.z(), b.z()) : Integer.compare(a.x(), b.x()));
        return Collections.unmodifiableList(l);
    }
}
