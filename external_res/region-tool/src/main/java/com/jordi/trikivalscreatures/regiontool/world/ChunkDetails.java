package com.jordi.trikivalscreatures.regiontool.world;

import com.jordi.trikivalscreatures.regiontool.mca.RegionFile;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtCompound;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtList;

import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Extra data for the selected-chunk bar, read on demand (one chunk): the top block and biome at the
 * chunk's centre column (under the roof in the Nether).
 *
 * @param surfaceBlock block id, or null
 * @param surfaceY     its height
 * @param biome        biome id, or null
 */
public record ChunkDetails(String surfaceBlock, int surfaceY, String biome) {

    private static final Set<String> AIR = Set.of("minecraft:air", "minecraft:cave_air", "minecraft:void_air");

    public static ChunkDetails read(DimensionIndex idx, int cx, int cz) throws IOException {
        Path file = idx.regionFiles.get(DimensionIndex.key(Math.floorDiv(cx, 32), Math.floorDiv(cz, 32)));
        if (file == null) return null;
        RegionFile rf = RegionFile.open(file);
        NbtCompound chunk;
        try (RandomAccessFile raf = new RandomAccessFile(file.toFile(), "r")) {
            chunk = rf.readChunk(raf, cx & 31, cz & 31, Set.of("sections"));
        }
        if (chunk == null) return null;
        NbtList secs = chunk.getList("sections");
        if (secs == null) return new ChunkDetails(null, 0, null);
        List<NbtCompound> sorted = new ArrayList<>();
        for (Object o : secs) if (o instanceof NbtCompound c) sorted.add(c);
        sorted.sort((a, b) -> Integer.compare(b.getInt("Y", 0), a.getInt("Y", 0)));
        boolean ceiling = idx.dimension.hasCeiling();
        int state = ceiling ? 0 : 2; // 0 above roof, 1 in roof, 2 below
        for (NbtCompound s : sorted) {
            NbtCompound bs = s.getCompound("block_states");
            if (bs == null || bs.getList("palette") == null) continue;
            NbtList pal = bs.getList("palette");
            long[] data = bs.getLongArray("data");
            int bits = Math.max(4, ceilLog2(pal.size()));
            for (int ly = 15; ly >= 0; ly--) {
                int v = value(data, bits, (ly << 8) | (8 << 4) | 8, pal.size());
                NbtCompound e = pal.getCompound(v);
                String name = e == null ? "minecraft:air" : e.getString("Name");
                boolean air = name == null || AIR.contains(name);
                if (state == 0) { if (!air) state = 1; continue; }
                if (state == 1) { if (air) state = 2; continue; }
                if (air) continue;
                return new ChunkDetails(name, s.getInt("Y", 0) * 16 + ly, biome(s, ly));
            }
        }
        return new ChunkDetails(null, 0, null);
    }

    private static String biome(NbtCompound s, int ly) {
        NbtCompound b = s.getCompound("biomes");
        if (b == null || b.getList("palette") == null || b.getList("palette").isEmpty()) return null;
        NbtList pal = b.getList("palette");
        if (pal.size() == 1) return String.valueOf(pal.get(0));
        int bits = Math.max(1, ceilLog2(pal.size()));
        int v = value(b.getLongArray("data"), bits, ((ly >> 2) << 4) | (2 << 2) | 2, pal.size());
        return String.valueOf(pal.get(v));
    }

    private static int value(long[] data, int bits, int idx, int paletteSize) {
        if (data == null || paletteSize <= 1) return 0;
        int vpl = 64 / bits;
        int li = idx / vpl;
        if (li >= data.length) return 0;
        int v = (int) ((data[li] >>> ((idx % vpl) * bits)) & ((1L << bits) - 1));
        return v < paletteSize ? v : 0;
    }

    private static int ceilLog2(int n) {
        return n <= 1 ? 0 : 32 - Integer.numberOfLeadingZeros(n - 1);
    }
}
