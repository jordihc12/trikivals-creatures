package com.jordi.trikivalscreatures.regiontool;

import com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog;
import com.jordi.trikivalscreatures.regiontool.data.DatapackRegions;
import com.jordi.trikivalscreatures.regiontool.data.DatapackSpawns;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Entry;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Kind;
import com.jordi.trikivalscreatures.regiontool.data.SpawnRow;
import com.jordi.trikivalscreatures.regiontool.edit.Kebab;
import com.jordi.trikivalscreatures.regiontool.edit.WorldModel;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.Dimension;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;
import com.jordi.trikivalscreatures.regiontool.world.WorldSave;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.BiConsumer;

/** Step 2 checks (editing model, no window), run from FormatChecks against the test world. */
final class EditChecks {

    private EditChecks() {
    }

    static void run(Path world, BiConsumer<String, Boolean> check) throws Exception {
        // ids from names (Jordi's rules + decision 18)
        check.accept("kebab: accents and symbols", Kebab.of("Nido  de Pejelagartos!").equals("nido-de-pejelagartos")
                && Kebab.of("Regi\u00f3n").equals("region") && Kebab.of("Pe\u00f1a").equals("pena")
                && Kebab.of("  --R\u00edo Ter__2 ").equals("rio-ter-2") && Kebab.of("").isEmpty());
        check.accept("kebab: typed id characters", Kebab.idChar('A') == 'a' && Kebab.idChar('\u00e9') == 'e'
                && Kebab.idChar(' ') == '-' && Kebab.idChar('_') == '-' && Kebab.idChar('7') == '7');

        WorldSave save = WorldSave.open(world);
        Map<String, DimensionIndex> idx = new LinkedHashMap<>();
        for (Dimension d : save.dimensions) idx.put(d.id(), DimensionIndex.scan(d, null));
        CreatureCatalog creatures = CreatureCatalog.read(world);
        check.accept("creature file read", creatures.present && creatures.creatures.size() == 2
                && creatures.byId("trikivals-creatures:pejelagarto").variants().size() == 5
                && creatures.byId("trikivals-creatures:pejelagarto").defaultMin() == 3
                && "water_ambient".equals(creatures.byId("trikivals-creatures:dracopez").spawnGroup()));

        Path lib = Files.createTempDirectory("tvc-lib").resolve("library.json");
        RegionCatalog cat = RegionCatalog.build(WorldModel.worldIds(WorldModel.chunkTags(idx).values()), WorldModel.worldCounts(WorldModel.chunkTags(idx).values()),
                DatapackRegions.read(world), DatapackSpawns.read(world), creatures, lib);
        check.accept("names from the creature file", "Oc\u00e9ano Atl\u00e1ntico".equals(cat.get(Kind.REGION, "oceano_atlantico").name)
                && "Nido de Pejelagartos".equals(cat.get(Kind.SUBREGION, "peje-nido").name));
        WorldModel m = new WorldModel(save, idx, WorldModel.chunkTags(idx), cat, creatures);
        String ow = Dimension.OVERWORLD;
        check.accept("counts at start", cat.get(Kind.REGION, "mallorca").chunkCount == 40 && cat.get(Kind.SUBREGION, "toledo").chunkCount == 17);

        // brush rules
        Entry mallorca = cat.get(Kind.REGION, "mallorca"), toledo = cat.get(Kind.SUBREGION, "toledo");
        ChunkTags t = new ChunkTags("oceano_atlantico", List.of("rio_ter"));
        check.accept("region brush sets the region", WorldModel.brushed(t, mallorca, false).equals(new ChunkTags("mallorca", List.of("rio_ter"))));
        check.accept("region eraser only erases its own region", WorldModel.brushed(t, mallorca, true).equals(t)
                && WorldModel.brushed(new ChunkTags("mallorca", List.of("x")), mallorca, true).equals(new ChunkTags(null, List.of("x"))));
        check.accept("subregion brush adds, eraser removes", WorldModel.brushed(t, toledo, false).equals(new ChunkTags("oceano_atlantico", List.of("rio_ter", "toledo")))
                && WorldModel.brushed(new ChunkTags(null, List.of("toledo", "a")), toledo, true).equals(new ChunkTags(null, List.of("a"))));

        // painting with undo / redo; only full chunks
        long k = DimensionIndex.key(10, 10);
        WorldModel.ChunkCommand stroke = m.new ChunkCommand(ow);
        stroke.change(k, WorldModel.brushed(m.tags(ow, k), mallorca, false));
        m.push(stroke);
        check.accept("paint: chunk 10,10 gets mallorca", "mallorca".equals(m.tags(ow, 10, 10).region()) && m.pendingChunks() == 1
                && mallorca.chunkCount == 41);
        long partialKey = m.partial(ow).get(0);
        long notFull = idx.get(ow).chunks.values().stream().filter(c -> !WorldModel.FULL.equals(c.status())).count();
        check.accept("every chunk can be painted, partly generated and never generated ones too (region map file)",
                m.paintable(ow, partialKey) && m.paintable(ow, k) && m.paintable(ow, DimensionIndex.key(5000, 5000))
                && m.partial(ow).size() == notFull && notFull == 2500 - 784);
        m.undo();
        check.accept("undo paint", m.tags(ow, 10, 10).isEmpty() && m.pendingChunks() == 0 && mallorca.chunkCount == 40);
        m.redo();
        check.accept("redo paint", "mallorca".equals(m.tags(ow, 10, 10).region()) && m.pendingChunks() == 1);
        m.undo();

        // create / edit / delete
        Entry isla = new Entry(Kind.REGION, "isla-norte");
        isla.name = "Isla Norte";
        isla.group = "Islas";
        isla.spawns.add(new SpawnRow("trikivals-creatures:pejelagarto", 25, 2, 4, List.of("sand")));
        m.create(isla);
        check.accept("create", cat.get(Kind.REGION, "isla-norte") != null && cat.groups().contains("Islas"));
        Entry edited = cat.get(Kind.REGION, "isla-norte").copy();
        edited.id = "isla-del-norte";
        edited.name = "Isla del Norte";
        m.edit(cat.get(Kind.REGION, "isla-norte"), edited);
        check.accept("edit (unused id can change)", cat.get(Kind.REGION, "isla-norte") == null && "Isla del Norte".equals(cat.get(Kind.REGION, "isla-del-norte").name));
        m.undo();
        check.accept("undo edit", cat.get(Kind.REGION, "isla-norte") != null && cat.get(Kind.REGION, "isla-del-norte") == null);
        m.delete(cat.get(Kind.SUBREGION, "toledo"));
        check.accept("delete removes it from every chunk", cat.get(Kind.SUBREGION, "toledo") == null && !m.tags(ow, 3, 3).subregions().contains("toledo")
                && m.pendingChunks() == 17);
        m.undo();
        check.accept("undo delete", cat.get(Kind.SUBREGION, "toledo") != null && m.tags(ow, 3, 3).subregions().contains("toledo")
                && m.pendingChunks() == 0 && cat.get(Kind.SUBREGION, "toledo").chunkCount == 17);
        check.accept("ids unique across kinds", cat.idTaken("toledo", null) && !cat.idTaken("nuevo", null)
                && cat.nameTaken(Kind.REGION, "  MALLORCA ", null));

        // library round trip
        cat.setFolded(Kind.SUBREGION, null, true);
        cat.get(Kind.REGION, "oceano_atlantico").visible = false;
        cat.save();
        RegionCatalog again = RegionCatalog.build(WorldModel.worldIds(WorldModel.chunkTags(idx).values()), WorldModel.worldCounts(WorldModel.chunkTags(idx).values()),
                DatapackRegions.read(world), DatapackSpawns.read(world), creatures, lib);
        Entry isla2 = again.get(Kind.REGION, "isla-norte");
        check.accept("library keeps unpainted regions, groups, creatures, eyes, folds", isla2 != null && "Islas".equals(isla2.group)
                && isla2.spawns.equals(List.of(new SpawnRow("trikivals-creatures:pejelagarto", 25, 2, 4, List.of("sand"))))
                && !again.get(Kind.REGION, "oceano_atlantico").visible && again.isFolded(Kind.SUBREGION, null));

        // world datapack spawns win over the library (decision 26)
        Path w2 = Files.createTempDirectory("tvc-world");
        Path sp = w2.resolve("datapacks/tvc-regions/data/trikivals-creatures/region_spawns");
        Files.createDirectories(sp);
        Files.writeString(sp.resolve("pejelagarto.json"), "{\"replace\": true, \"entries\": ["
                + "{\"region\": \"isla-norte\", \"weight\": 7}, {\"subregion\": \"toledo\", \"weight\": 0, \"group\": [1, 2], \"variants\": [\"jungle\"]}]}");
        DatapackSpawns ds = DatapackSpawns.read(w2);
        check.accept("datapack spawn files read", ds.byRegion.get("isla-norte").get(0).weight() == 7
                && ds.bySubregion.get("toledo").equals(List.of(new SpawnRow("trikivals-creatures:pejelagarto", 0, 1, 2, List.of("jungle")))));
        RegionCatalog third = RegionCatalog.build(WorldModel.worldIds(WorldModel.chunkTags(idx).values()), WorldModel.worldCounts(WorldModel.chunkTags(idx).values()),
                DatapackRegions.read(world), ds, creatures, lib);
        check.accept("world's spawn rows win", third.get(Kind.REGION, "isla-norte").spawns.get(0).weight() == 7
                && "Islas".equals(third.get(Kind.REGION, "isla-norte").group));
    }
}
