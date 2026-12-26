package com.jordi.trikivalscreatures.regiontool;

import com.jordi.trikivalscreatures.regiontool.data.DatapackRegions;
import com.jordi.trikivalscreatures.regiontool.data.Json;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.mca.RegionFile;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtCompound;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtIO;
import com.jordi.trikivalscreatures.regiontool.render.TerrainRenderer;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.Dimension;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;
import com.jordi.trikivalscreatures.regiontool.world.WorldSave;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.RandomAccessFile;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Checks against the test world (external_res/region-tool/test-world, made with the mod and
 * /tvcregion, commands in test-world-commands.txt; creature file written by the mod). Plain main, no test library.
 * Exit code 1 on failure.
 */
public final class FormatChecks {

    private static int failures;

    public static void main(String[] args) throws Exception {
        Path world = Path.of(args.length > 0 ? args[0] : "test-world");
        WorldSave save = WorldSave.open(world);
        check("dimensions found", save.dimensions.size() == 2, save.dimensions.toString());
        Map<String, DimensionIndex> idx = new LinkedHashMap<>();
        for (Dimension d : save.dimensions) idx.put(d.id(), DimensionIndex.scan(d, null));
        DimensionIndex ow = idx.get(Dimension.OVERWORLD), nether = idx.get(Dimension.NETHER);
        check("overworld chunks read", ow.chunks.size() == 2500 && ow.unreadable.isEmpty(), ow.chunks.size() + " chunks, " + ow.unreadable.size() + " unreadable");

        // Region data written by /tvcregion (see test-world-commands.txt)
        check("chunk 3,3", ow.tagsAt(3, 3).equals(new ChunkTags("mallorca", List.of("peje-nido", "toledo"))), ow.tagsAt(3, 3).toString());
        check("chunk 0,0", ow.tagsAt(0, 0).equals(new ChunkTags("mallorca", List.of("rio_ter"))), ow.tagsAt(0, 0).toString());
        check("chunk -1,-1 (subregion without region)", ow.tagsAt(-1, -1).equals(new ChunkTags(null, List.of("rio_ter"))), ow.tagsAt(-1, -1).toString());
        check("chunk -5,-5", ow.tagsAt(-5, -5).equals(new ChunkTags("oceano_atlantico", List.of("lago_hylia"))), ow.tagsAt(-5, -5).toString());
        check("chunk 4,5", ow.tagsAt(4, 5).equals(new ChunkTags("mallorca", List.of("bilbao"))), ow.tagsAt(4, 5).toString());
        check("untagged chunk 10,10", ow.tagsAt(10, 10).isEmpty(), ow.tagsAt(10, 10).toString());
        check("nether chunk 1,1", nether.tagsAt(1, 1).equals(new ChunkTags("mallorca", List.of("peje-nido"))), nether.tagsAt(1, 1).toString());

        Map<String, Integer> r = new HashMap<>(), s = new HashMap<>();
        for (DimensionIndex d : idx.values()) d.countUsage(r, s);
        check("region counts", r.equals(Map.of("mallorca", 40, "oceano_atlantico", 36)), r.toString());
        check("subregion counts", s.equals(Map.of("peje-nido", 8, "bilbao", 4, "toledo", 17, "lago_hylia", 4, "rio_ter", 4)), s.toString());
        RegionCatalog cat = RegionCatalog.build(com.jordi.trikivalscreatures.regiontool.edit.WorldModel.worldIds(com.jordi.trikivalscreatures.regiontool.edit.WorldModel.chunkTags(idx).values()),
                com.jordi.trikivalscreatures.regiontool.edit.WorldModel.worldCounts(com.jordi.trikivalscreatures.regiontool.edit.WorldModel.chunkTags(idx).values()), DatapackRegions.read(world),
                com.jordi.trikivalscreatures.regiontool.data.DatapackSpawns.read(world),
                com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog.read(world), null);
        check("catalog", cat.entries(RegionCatalog.Kind.REGION).size() == 2 && cat.entries(RegionCatalog.Kind.SUBREGION).size() == 5, "");

        // NBT read -> write gives the same bytes (needed for saving in step 3)
        int same = 0, diff = 0;
        for (Path f : DimensionIndex.listRegionFiles(ow.dimension)) {
            RegionFile rf = RegionFile.open(f);
            try (RandomAccessFile raf = new RandomAccessFile(f.toFile(), "r")) {
                for (int z = 0; z < 32; z++) {
                    for (int x = 0; x < 32; x++) {
                        byte[] raw = rf.readChunkBytes(raf, x, z);
                        if (raw == null) continue;
                        NbtCompound c = NbtIO.read(new DataInputStream(new ByteArrayInputStream(raw)));
                        ByteArrayOutputStream bo = new ByteArrayOutputStream();
                        NbtIO.write(new DataOutputStream(bo), c);
                        if (java.util.Arrays.equals(raw, bo.toByteArray())) same++; else diff++;
                    }
                }
            }
        }
        check("NBT round trip", diff == 0 && same == 2500, same + " same, " + diff + " different");

        // Rendering works and gives terrain where chunks are full
        TerrainRenderer.RegionTile t = TerrainRenderer.render(ow.regionFiles.get(DimensionIndex.key(0, 0)), ow.dimension);
        int argb = t.image().getRGB(8 * 16, 8 * 16);
        check("render r.0.0", (argb >>> 24) == 255, Integer.toHexString(argb));

        // JSON round trip with accents
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("name", "Oc\u00e9ano Atl\u00e1ntico");
        m.put("list", new ArrayList<Object>(List.of(1L, "a", true)));
        Object back = Json.parse(Json.write(m));
        check("JSON round trip", m.equals(back), String.valueOf(back));

        // Step 2: editing model
        EditChecks.run(world, (name, ok) -> check(name, ok, "see EditChecks"));
        SaveChecks.run(world, (name, ok) -> check(name, ok, "see SaveChecks"));
        // Step 4: spawns here (same rule as the mod)
        SpawnChecks.run(world, (name, ok) -> check(name, ok, "see SpawnChecks"));
        // Step 4 part 2: automatic colours and patterns
        ColourChecks.run(world, (name, ok) -> check(name, ok, "see ColourChecks"));

        System.out.println(failures == 0 ? "ALL CHECKS PASSED" : failures + " CHECK(S) FAILED");
        System.exit(failures == 0 ? 0 : 1);
    }

    private static void check(String name, boolean ok, String detail) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + name + (ok ? "" : "  -> " + detail));
        if (!ok) failures++;
    }
}
