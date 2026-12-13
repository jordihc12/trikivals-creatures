package com.jordi.trikivalscreatures.regiontool.render;

import com.jordi.trikivalscreatures.regiontool.mca.RegionFile;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtCompound;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtList;
import com.jordi.trikivalscreatures.regiontool.world.Dimension;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;

/**
 * Renders one region file to a 512 x 512 image (one pixel per block column), MCA Selector style:
 * the colour of the top block (biome tinted), water shown over its floor and darker with depth,
 * and light/shadow from the height difference with the block to the north. In dimensions with a
 * ceiling (the Nether) it shows the first floor under the bedrock roof.
 */
public final class TerrainRenderer {

    /** A rendered region file. {@code present[i]} tells which of its 1024 chunks exist (index x + z * 32). */
    public record RegionTile(int regionX, int regionZ, BufferedImage image, boolean[] present) {
    }

    private static final Set<String> KEEP = Set.of("sections");
    private static final int VOID_RGB = 0x0E0E12, BROKEN_RGB = 0x802020;
    private static final int NO_HEIGHT = Integer.MIN_VALUE;

    private TerrainRenderer() {
    }

    public static RegionTile render(Path regionPath, Dimension dim) throws IOException {
        RegionFile rf = RegionFile.open(regionPath);
        int[] argb = new int[512 * 512];
        int[] height = new int[512 * 512];
        boolean[] water = new boolean[512 * 512];
        java.util.Arrays.fill(height, NO_HEIGHT);
        boolean[] present = new boolean[1024];
        try (RandomAccessFile raf = new RandomAccessFile(regionPath.toFile(), "r")) {
            for (int lz = 0; lz < 32; lz++) {
                for (int lx = 0; lx < 32; lx++) {
                    if (!rf.hasChunk(lx, lz)) continue;
                    present[RegionFile.index(lx, lz)] = true;
                    try {
                        NbtCompound chunk = rf.readChunk(raf, lx, lz, KEEP);
                        renderChunk(chunk, dim.hasCeiling(), lx * 16, lz * 16, argb, height, water);
                    } catch (IOException | RuntimeException e) {
                        for (int z = 0; z < 16; z++) for (int x = 0; x < 16; x++) argb[(lz * 16 + z) * 512 + lx * 16 + x] = 0xFF000000 | BROKEN_RGB;
                    }
                }
            }
        }
        // Hill shading: compare with the column to the north (z - 1).
        for (int z = 0; z < 512; z++) {
            for (int x = 0; x < 512; x++) {
                int i = z * 512 + x;
                int h = height[i];
                if (h == NO_HEIGHT || water[i] || z == 0) continue;
                int hn = height[i - 512];
                if (hn == NO_HEIGHT) continue;
                double f = h > hn ? 1.12 : h < hn ? 0.86 : 1.0;
                if (f != 1.0) argb[i] = 0xFF000000 | BlockColors.shade(argb[i] & 0xFFFFFF, f);
            }
        }
        BufferedImage img = new BufferedImage(512, 512, BufferedImage.TYPE_INT_ARGB);
        img.setRGB(0, 0, 512, 512, argb, 0, 512);
        return new RegionTile(rf.regionX, rf.regionZ, img, present);
    }

    /** One decoded section: block palette + packed indices, biome palette + packed indices. */
    private static final class Section {
        int y;
        BlockColors.Info[] palette;
        long[] data;
        int bits;
        String[] biomes;
        long[] biomeData;
        int biomeBits;

        BlockColors.Info block(int x, int y, int z) {
            if (data == null || palette.length == 1) return palette[0];
            int idx = (y << 8) | (z << 4) | x;
            int vpl = 64 / bits;
            int li = idx / vpl;
            if (li >= data.length) return palette[0];
            int v = (int) ((data[li] >>> ((idx % vpl) * bits)) & ((1L << bits) - 1));
            return v < palette.length ? palette[v] : palette[0];
        }

        String biome(int x, int y, int z) {
            if (biomes == null || biomes.length == 0) return null;
            if (biomeData == null || biomes.length == 1) return biomes[0];
            int idx = ((y >> 2) << 4) | ((z >> 2) << 2) | (x >> 2);
            int vpl = 64 / biomeBits;
            int li = idx / vpl;
            if (li >= biomeData.length) return biomes[0];
            int v = (int) ((biomeData[li] >>> ((idx % vpl) * biomeBits)) & ((1L << biomeBits) - 1));
            return v < biomes.length ? biomes[v] : biomes[0];
        }
    }

    private static List<Section> sections(NbtCompound chunk) {
        List<Section> out = new ArrayList<>();
        NbtList list = chunk == null ? null : chunk.getList("sections");
        if (list == null) return out;
        for (Object o : list) {
            if (!(o instanceof NbtCompound sc)) continue;
            NbtCompound bs = sc.getCompound("block_states");
            if (bs == null) continue;
            NbtList pal = bs.getList("palette");
            if (pal == null || pal.isEmpty()) continue;
            Section s = new Section();
            s.y = sc.getInt("Y", 0);
            s.palette = new BlockColors.Info[pal.size()];
            boolean allAir = true;
            for (int i = 0; i < pal.size(); i++) {
                NbtCompound e = pal.getCompound(i);
                String name = e == null ? "minecraft:air" : e.getString("Name");
                s.palette[i] = BlockColors.of(name == null ? "minecraft:air" : name);
                allAir &= s.palette[i].air();
            }
            if (allAir) continue;
            s.data = bs.getLongArray("data");
            s.bits = Math.max(4, ceilLog2(pal.size()));
            NbtCompound bio = sc.getCompound("biomes");
            if (bio != null && bio.getList("palette") != null) {
                NbtList bp = bio.getList("palette");
                s.biomes = new String[bp.size()];
                for (int i = 0; i < bp.size(); i++) s.biomes[i] = String.valueOf(bp.get(i));
                s.biomeData = bio.getLongArray("data");
                s.biomeBits = Math.max(1, ceilLog2(bp.size()));
            }
            out.add(s);
        }
        out.sort((a, b) -> Integer.compare(b.y, a.y));
        return out;
    }

    private static int ceilLog2(int n) {
        return n <= 1 ? 0 : 32 - Integer.numberOfLeadingZeros(n - 1);
    }

    private static void renderChunk(NbtCompound chunk, boolean ceiling, int px, int pz, int[] argb, int[] height, boolean[] water) {
        List<Section> secs = sections(chunk);
        for (int z = 0; z < 16; z++) {
            for (int x = 0; x < 16; x++) {
                int i = (pz + z) * 512 + px + x;
                int[] result = column(secs, x, z, ceiling);
                argb[i] = result[0] == VOID_RGB ? 0 : 0xFF000000 | result[0];
                height[i] = result[1];
                water[i] = result[2] != 0;
            }
        }
    }

    /** Returns {rgb, topY, isWater}. */
    private static int[] column(List<Section> secs, int x, int z, boolean ceiling) {
        final int ABOVE = 0, ROOF = 1, BELOW = 2;
        int state = ceiling ? ABOVE : BELOW;
        int waterTop = NO_HEIGHT;
        int waterRgb = 0;
        BlockColors.Info roofInfo = null;
        Section roofSec = null;
        int roofY = 0;
        for (Section s : secs) {
            for (int ly = 15; ly >= 0; ly--) {
                BlockColors.Info b = s.block(x, ly, z);
                int wy = s.y * 16 + ly;
                if (state == ABOVE) {
                    if (!b.air()) {
                        state = ROOF;
                        roofInfo = b;
                        roofSec = s;
                        roofY = wy;
                    }
                    continue;
                }
                if (state == ROOF) {
                    if (b.air()) state = BELOW;
                    continue;
                }
                if (b.air()) continue;
                if (b.water()) {
                    if (waterTop == NO_HEIGHT) {
                        waterTop = wy;
                        waterRgb = Biomes.of(s.biome(x, ly & 15, z)).water();
                    }
                    continue;
                }
                int rgb = colour(b, s.biome(x, ly, z));
                if (waterTop != NO_HEIGHT) {
                    int depth = waterTop - wy;
                    double t = Math.min(0.9, 0.55 + depth * 0.035);
                    return new int[]{BlockColors.mix(rgb, BlockColors.shade(waterRgb, 0.85), t), waterTop, 1};
                }
                return new int[]{rgb, wy, 0};
            }
        }
        if (waterTop != NO_HEIGHT) return new int[]{BlockColors.shade(waterRgb, 0.6), waterTop, 1};
        if (roofInfo != null) return new int[]{colour(roofInfo, roofSec.biome(x, roofY & 15, z)), roofY, 0};
        return new int[]{VOID_RGB, NO_HEIGHT, 0};
    }

    private static int colour(BlockColors.Info b, String biome) {
        return switch (b.tint()) {
            case BlockColors.TINT_GRASS -> BlockColors.shade(Biomes.of(biome).grass(), 0.92);
            case BlockColors.TINT_FOLIAGE -> BlockColors.shade(Biomes.of(biome).foliage(), 0.85);
            case BlockColors.TINT_WATER -> Biomes.of(biome).water();
            default -> b.rgb();
        };
    }
}
