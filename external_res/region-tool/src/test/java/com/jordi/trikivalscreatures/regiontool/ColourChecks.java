package com.jordi.trikivalscreatures.regiontool;

import com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog;
import com.jordi.trikivalscreatures.regiontool.data.DatapackRegions;
import com.jordi.trikivalscreatures.regiontool.data.DatapackSpawns;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Entry;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Kind;
import com.jordi.trikivalscreatures.regiontool.edit.Colours;
import com.jordi.trikivalscreatures.regiontool.edit.WorldModel;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.Dimension;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;
import com.jordi.trikivalscreatures.regiontool.world.WorldSave;

import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.BiConsumer;

/** Step 4 part 2 checks: palettes without greys, automatic colours and patterns (no window). */
final class ColourChecks {

    private ColourChecks() {
    }

    static void run(Path world, BiConsumer<String, Boolean> check) throws Exception {
        boolean noGreys = true;
        for (Kind k : Kind.values()) {
            for (int c : RegionCatalog.palette(k)) {
                int r = (c >> 16) & 0xFF, g = (c >> 8) & 0xFF, b = c & 0xFF;
                if (Math.max(r, Math.max(g, b)) - Math.min(r, Math.min(g, b)) < 60) noGreys = false;
            }
        }
        check.accept("palettes have no greys, white or black (they are the filter's colours)", noGreys);

        WorldSave save = WorldSave.open(world);
        Map<String, DimensionIndex> idx = new LinkedHashMap<>();
        for (Dimension d : save.dimensions) idx.put(d.id(), DimensionIndex.scan(d, null));
        CreatureCatalog creatures = CreatureCatalog.read(world);
        RegionCatalog cat = RegionCatalog.build(WorldModel.worldIds(WorldModel.chunkTags(idx).values()), WorldModel.worldCounts(WorldModel.chunkTags(idx).values()),
                DatapackRegions.read(world), DatapackSpawns.read(world), creatures, null);
        WorldModel m = new WorldModel(save, idx, WorldModel.chunkTags(idx), cat, creatures);
        String ow = Dimension.OVERWORLD;

        Entry bilbao = cat.get(Kind.SUBREGION, "bilbao");
        bilbao.colour = 0xFFFFFF;
        cat.recolour();
        check.accept("an old grey / white colour is replaced by a palette colour", bilbao.colour != 0xFFFFFF
                && java.util.Arrays.stream(RegionCatalog.SUBREGION_PALETTE).anyMatch(c -> c == bilbao.colour));
        check.accept("every sub-region has a pattern", cat.entries(Kind.SUBREGION).stream().allMatch(e -> e.pattern >= 0 && e.pattern < RegionCatalog.PATTERNS));

        // a stroke that makes Mallorca touch Oceano (same colour): Mallorca, the one painted, changes; undo puts it back
        Entry mallorca = cat.get(Kind.REGION, "mallorca"), oceano = cat.get(Kind.REGION, "oceano_atlantico");
        oceano.colour = mallorca.colour;
        int before = mallorca.colour;
        long next = -1;
        for (long k : m.tagged(ow)) {
            if (!"oceano_atlantico".equals(m.tags(ow, k).region())) continue;
            int x = DimensionIndex.keyX(k), z = DimensionIndex.keyZ(k);
            for (long n : new long[]{DimensionIndex.key(x + 1, z), DimensionIndex.key(x, z + 1)}) {
                if (next < 0 && m.tags(ow, n).isEmpty() && m.paintable(ow, n)) next = n;
            }
        }
        WorldModel.ChunkCommand cc = m.new ChunkCommand(ow);
        cc.painted = mallorca;
        cc.change(next, WorldModel.brushed(m.tags(ow, next), mallorca, false));
        m.push(cc);
        check.accept("a clash after painting: the painted region gets a new colour, the neighbour keeps its own",
                mallorca.colour != before && oceano.colour == before && !cc.colourChanges().isEmpty());
        m.undo();
        check.accept("undo of the stroke puts the colour back too", mallorca.colour == before && m.tags(ow, next).isEmpty());
        m.redo();
        check.accept("redo gives the new colour again", mallorca.colour != before);
        m.undo();
        oceano.colour = RegionCatalog.REGION_PALETTE[1] == before ? RegionCatalog.REGION_PALETTE[2] : RegionCatalog.REGION_PALETTE[1];

        // sub-regions sharing a chunk (peje-nido + toledo on 3,3): different patterns; not too close to Mallorca
        Entry nido = cat.get(Kind.SUBREGION, "peje-nido"), toledo = cat.get(Kind.SUBREGION, "toledo");
        nido.pattern = toledo.pattern;
        nido.colour = mallorca.colour;
        Colours.fixAll(m, null);
        check.accept("sub-regions in the same chunk get different patterns", nido.pattern != toledo.pattern);
        int r1 = (nido.colour >> 16) & 0xFF, g1 = (nido.colour >> 8) & 0xFF, b1 = nido.colour & 0xFF;
        int r2 = (mallorca.colour >> 16) & 0xFF, g2 = (mallorca.colour >> 8) & 0xFF, b2 = mallorca.colour & 0xFF;
        double d = Math.sqrt(Math.pow(r1 - r2, 2) + Math.pow(g1 - g2, 2) + Math.pow(b1 - b2, 2));
        check.accept("a sub-region's colour stands out from the region under it", d >= 120);
        int c2 = mallorca.colour;
        Colours.fixAll(m, null);
        check.accept("colours are stable: nothing changes without a clash", mallorca.colour == c2);
        check.accept("the region data itself isn't touched by colour changes", m.tags(ow, 3, 3).equals(new ChunkTags("mallorca",
                m.tags(ow, 3, 3).subregions())));
    }
}
