package com.jordi.trikivalscreatures.regiontool;

import com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Entry;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Kind;
import com.jordi.trikivalscreatures.regiontool.data.SpawnResolver;
import com.jordi.trikivalscreatures.regiontool.data.SpawnRow;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;

import java.nio.file.Path;
import java.util.List;
import java.util.function.BiConsumer;

/**
 * Step 4 checks: "Aparece aqui" resolves like the mod (RegionSpawns.matchingEntry), with the mod's shipped example
 * data (claude/region-spawning.md) and the same cases as the testing guide's G10-7, G10-8 and G10-9.
 */
final class SpawnChecks {

    private static final String PEJE = "trikivals-creatures:pejelagarto", DRACO = "trikivals-creatures:dracopez";

    private SpawnChecks() {
    }

    static void run(Path world, BiConsumer<String, Boolean> check) {
        CreatureCatalog creatures = CreatureCatalog.read(world);
        RegionCatalog cat = new RegionCatalog();
        add(cat, Kind.REGION, "mallorca", row(PEJE, 20, 0, 0));
        add(cat, Kind.REGION, "oceano_atlantico", row(DRACO, 6, 0, 0));
        add(cat, Kind.SUBREGION, "peje-nido", row(PEJE, 50, 3, 6));
        add(cat, Kind.SUBREGION, "toledo", new SpawnRow(PEJE, 30, 0, 0, List.of("sand", "jungle")));
        add(cat, Kind.SUBREGION, "bilbao", row(PEJE, 0, 0, 0));
        add(cat, Kind.SUBREGION, "lago_hylia", row(DRACO, 10, 2, 4));
        add(cat, Kind.SUBREGION, "rio_ter", row(DRACO, 4, 0, 0));
        add(cat, Kind.SUBREGION, "zeta", row(PEJE, 35, 0, 0));
        add(cat, Kind.SUBREGION, "alfa", row(PEJE, 35, 2, 2));
        add(cat, Kind.SUBREGION, "palma", row(PEJE, 0, 0, 0));
        add(cat, Kind.SUBREGION, "selva", row(PEJE, 30, 0, 0), row("othermod:thing", 5, 0, 0));

        SpawnResolver.Result r = one(cat, creatures, new ChunkTags("mallorca", List.of("peje-nido", "toledo")), PEJE);
        check.accept("spawns here (G10-7): mallorca + peje-nido + toledo -> 50, group 3-6, biome rule, by peje-nido",
                r != null && r.weight() == 50 && r.minGroup() == 3 && r.maxGroup() == 6 && !r.defaultGroup()
                        && r.variants().isEmpty() && "peje-nido".equals(r.winner().entry().id) && r.others().size() == 2
                        && "mallorca".equals(r.others().get(r.others().size() - 1).entry().id));

        r = one(cat, creatures, new ChunkTags("mallorca", List.of("toledo")), PEJE);
        check.accept("spawns here (G10-8): without peje-nido -> toledo 30, variants sand + jungle",
                r != null && r.weight() == 30 && r.variants().equals(List.of("sand", "jungle")) && "toledo".equals(r.winner().entry().id));

        r = one(cat, creatures, new ChunkTags("mallorca", List.of("toledo", "bilbao")), PEJE);
        check.accept("spawns here (G10-8): + bilbao 0 -> toledo 30 still wins (highest sub-region)",
                r != null && r.weight() == 30 && "toledo".equals(r.winner().entry().id));

        r = one(cat, creatures, new ChunkTags("mallorca", List.of("bilbao")), PEJE);
        check.accept("spawns here (G10-9): mallorca + bilbao -> weight 0 from bilbao, doesn't spawn",
                r != null && r.weight() == 0 && !r.spawns() && "bilbao".equals(r.winner().entry().id));

        r = one(cat, creatures, new ChunkTags("mallorca", List.of()), PEJE);
        check.accept("spawns here: region only -> 20 with the default group 3-6",
                r != null && r.weight() == 20 && r.defaultGroup() && r.minGroup() == 3 && r.maxGroup() == 6 && r.others().isEmpty());

        r = one(cat, creatures, new ChunkTags(null, List.of("lago_hylia")), DRACO);
        check.accept("spawns here (G10-16): a sub-region without a region works; DracoPez is water",
                r != null && r.weight() == 10 && r.minGroup() == 2 && r.water()
                        && SpawnResolver.resolve(cat, creatures, new ChunkTags(null, List.of("lago_hylia"))).size() == 1);

        r = one(cat, creatures, new ChunkTags(null, List.of("zeta", "alfa")), PEJE);
        check.accept("spawns here: a tie goes to the sub-region with the smallest id (spawn-file order)",
                r != null && "alfa".equals(r.winner().entry().id) && r.minGroup() == 2);

        r = one(cat, creatures, new ChunkTags(null, List.of("palma", "selva")), PEJE);
        check.accept("spawns here: weight 0 only blocks when it's the highest sub-region (palma 0 + selva 30 -> 30)",
                r != null && r.weight() == 30);

        List<SpawnResolver.Result> all = SpawnResolver.resolve(cat, creatures, new ChunkTags("oceano_atlantico", List.of("selva", "rio_ter")));
        check.accept("spawns here: creature-file order, unknown creatures last (default group 1)",
                all.size() == 3 && PEJE.equals(all.get(0).creature()) && DRACO.equals(all.get(1).creature())
                        && all.get(1).weight() == 4 && "othermod:thing".equals(all.get(2).creature()) && all.get(2).info() == null
                        && all.get(2).minGroup() == 1);

        check.accept("spawns here: no region data / unknown ids -> nothing",
                SpawnResolver.resolve(cat, creatures, ChunkTags.EMPTY).isEmpty()
                        && SpawnResolver.resolve(cat, creatures, new ChunkTags("narnia", List.of("nope"))).isEmpty());
    }

    private static SpawnResolver.Result one(RegionCatalog cat, CreatureCatalog creatures, ChunkTags t, String creature) {
        return SpawnResolver.resolve(cat, creatures, t, creature);
    }

    private static SpawnRow row(String creature, int weight, int min, int max) {
        return new SpawnRow(creature, weight, min, max, List.of());
    }

    private static void add(RegionCatalog cat, Kind kind, String id, SpawnRow... rows) {
        Entry e = new Entry(kind, id);
        e.spawns = new java.util.ArrayList<>(List.of(rows));
        cat.add(e);
    }
}
