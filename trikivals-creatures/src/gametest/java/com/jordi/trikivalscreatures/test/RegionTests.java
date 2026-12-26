package com.jordi.trikivalscreatures.test;

import com.jordi.trikivalscreatures.entity.ModEntities;
import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.dracopez.DracoPezEntity;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoEntity;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoVariant;
import com.jordi.trikivalscreatures.test.TestHelper.Claim;
import com.mojang.brigadier.tree.CommandNode;
import com.jordi.trikivalscreatures.world.region.ChunkRegions;
import com.jordi.trikivalscreatures.world.region.RegionDataLoader;
import com.jordi.trikivalscreatures.world.region.RegionMap;
import com.jordi.trikivalscreatures.world.region.RegionSpawns;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnReason;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.Identifier;
import net.minecraft.util.collection.Weighted;
import net.minecraft.world.World;
import net.minecraft.world.biome.Biome;
import net.minecraft.world.biome.SpawnSettings;

import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

/**
 * Region Spawning tests: preset {@code region}, testing guide Group 10 (test ids
 * {@code trikivals-creatures-test:region_tests_g10_<step>_...}).
 * <p>Plain vanilla GameTests (no Fabric GameTest API, which doesn't work in a production game): every public
 * {@code void x(TestContext)} method is registered as a test function by {@link TestRegistration}, and each needs a
 * test instance file {@code data/trikivals-creatures-test/test_instance/region_tests_<method>.json} (structure
 * {@code minecraft:empty}, max ticks...). The session reports a method without its file.
 * <p>Uses the test-only data shipped in tvc-tests.jar ({@code tvctest_*} ids, see
 * {@code data/trikivals-creatures/regions/tvctest_regions.json} and {@code region_spawns/*.json} in the test
 * resources), so the tests keep working when the real regions replace the example ones:
 * <ul>
 *     <li>Pejelagarto: region tvctest_island 20 (default group); tvctest_nest 50, group 2-2; tvctest_desert 30,
 *     variants sand; tvctest_block 0; tvctest_lone 15; two broken entries (on purpose).</li>
 *     <li>DracoPez: region tvctest_sea 6; tvctest_lake 10, group 2-4.</li>
 *     <li>Region map ({@code region_map/minecraft/overworld.json}, {@code the_nether.json}, {@code no_dimension.json}):
 *     chunks on rows z 5000-5001 (far from the claimed chunks on z 4000), with broken parts on purpose (G10-32).</li>
 * </ul>
 * Tests tag their claimed chunk in memory ({@link Claim#set}); the real region map comes from data packs.
 * Each test works in its own far-away chunk (see {@link TestHelper#claimChunk}).
 */
public class RegionTests {
    private static final String ISLAND = "tvctest_island";
    private static final String SEA = "tvctest_sea";
    private static final String NEST = "tvctest_nest";
    private static final String DESERT = "tvctest_desert";
    private static final String BLOCK = "tvctest_block";
    private static final String LONE = "tvctest_lone";
    private static final String LAKE = "tvctest_lake";

    /** Runs {@code body} with a claimed chunk of the test's world, always releases it, then passes the test. */
    private static void inChunk(TestContext ctx, Consumer<Claim> body) {
        inChunk(ctx, ctx.getWorld(), body);
    }

    private static void inChunk(TestContext ctx, ServerWorld world, Consumer<Claim> body) {
        Claim claim = TestHelper.claimChunk(world);
        try {
            body.accept(claim);
        } finally {
            TestHelper.release(claim);
        }
        ctx.complete();
    }

    private static int defaultMin(CreatureDefinition<?> definition) {
        return definition.spawnRules().minGroup();
    }

    private static int defaultMax(CreatureDefinition<?> definition) {
        return definition.spawnRules().maxGroup();
    }

    //region DATA
    /** G10-1: the region data (mod + test pack) is loaded; the two broken test entries were reported and skipped. */
    public void g10_01_data_loaded(TestContext ctx) {
        String step = "G10-1";
        TestHelper.check(ctx, step, RegionSpawns.regionList().hasRegion(ISLAND), "region list has no " + ISLAND + " (test data not loaded?)");
        TestHelper.check(ctx, step, RegionSpawns.regionList().hasSubregion(NEST), "region list has no " + NEST);
        RegionSpawns.Resolved island = RegionSpawns.resolve(ModEntities.PEJELAGARTO, new ChunkRegions(ISLAND, List.of()));
        TestHelper.check(ctx, step, island != null && island.weight() == 20, "Pejelagarto in " + ISLAND + " should resolve to weight 20, got " + (island == null ? "nothing" : island.weight()));

        List<String> warnings = RegionDataLoader.lastWarnings();
        TestHelper.check(ctx, step, warnings.stream().anyMatch(w -> w.contains("exactly one of 'region' or 'subregion'")),
                "no warning for the test entry with both region and subregion; warnings: " + warnings);
        TestHelper.check(ctx, step, warnings.stream().anyMatch(w -> w.contains("unknown variant 'blue'")),
                "no warning for the test entry with variant 'blue'; warnings: " + warnings);
        // The bad-variant entry is kept with its good variant
        RegionSpawns.Resolved bad = RegionSpawns.resolve(ModEntities.PEJELAGARTO, new ChunkRegions(null, List.of("tvctest_badvariant")));
        TestHelper.check(ctx, step, bad != null && bad.variants().equals(List.of("plains")),
                "the entry with variants [blue, plains] should be kept with [plains], got " + (bad == null ? "nothing" : bad.variants()));
        ctx.complete();
    }

    /** G10-4: a chunk nobody tagged has no region data. */
    public void g10_04_fresh_chunk_has_no_data(TestContext ctx) {
        inChunk(ctx, c -> TestHelper.check(ctx, "G10-4", c.regions().isEmpty(), "fresh chunk has data: " + c.regions()));
    }

    /** G10-7: what /tvcregion get shows: weight, group and variants of the entry that counts. */
    public void g10_07_resolved_values(TestContext ctx) {
        String step = "G10-7";
        CreatureDefinition<?> peje = PejelagartoEntity.DEFINITION;
        RegionSpawns.Resolved nest = RegionSpawns.resolve(ModEntities.PEJELAGARTO, new ChunkRegions(ISLAND, List.of(NEST)));
        TestHelper.check(ctx, step, nest != null, "nothing resolves in " + ISLAND + " + " + NEST);
        TestHelper.checkEquals(ctx, step, 50, nest.weight(), "weight in " + NEST);
        TestHelper.checkEquals(ctx, step, "2-2", nest.minGroup() + "-" + nest.maxGroup(), "group in " + NEST);
        TestHelper.checkEquals(ctx, step, NEST, nest.entry().subregion(), "entry that counts");

        RegionSpawns.Resolved island = RegionSpawns.resolve(ModEntities.PEJELAGARTO, new ChunkRegions(ISLAND, List.of()));
        TestHelper.checkEquals(ctx, step, defaultMin(peje) + "-" + defaultMax(peje), island.minGroup() + "-" + island.maxGroup(),
                "region entry without group uses the Java default");
        TestHelper.checkEquals(ctx, step, List.of(), island.variants(), "variants of the region entry");

        RegionSpawns.Resolved desert = RegionSpawns.resolve(ModEntities.PEJELAGARTO, new ChunkRegions(ISLAND, List.of(DESERT)));
        TestHelper.checkEquals(ctx, step, List.of("sand"), desert.variants(), "variants in " + DESERT);

        TestHelper.check(ctx, step, RegionSpawns.resolve(ModEntities.DRACOPEZ, new ChunkRegions(ISLAND, List.of(NEST))) == null,
                "DracoPez has no entry for " + ISLAND + "/" + NEST + " but something resolved");
        ctx.complete();
    }

    /** G10-8: the highest subregion weight counts (changing the chunk's subregions changes the weight). */
    public void g10_08_highest_subregion_wins(TestContext ctx) {
        inChunk(ctx, c -> {
            String step = "G10-8";
            c.set(new ChunkRegions(ISLAND, List.of(NEST, DESERT)));
            TestHelper.checkEquals(ctx, step, 50, weight(c), "nest (50) and desert (30)");
            c.set(new ChunkRegions(ISLAND, List.of(DESERT)));
            TestHelper.checkEquals(ctx, step, 30, weight(c), "desert only");
            c.set(new ChunkRegions(ISLAND, List.of(DESERT, BLOCK)));
            TestHelper.checkEquals(ctx, step, 30, weight(c), "desert (30) beats block (0)");
        });
    }

    /** G10-9: a weight-0 subregion stops spawning inside a region (also in the real spawn list). */
    public void g10_09_weight_zero_blocks(TestContext ctx) {
        inChunk(ctx, c -> {
            c.set(new ChunkRegions(ISLAND, List.of(BLOCK)));
            TestHelper.checkEquals(ctx, "G10-9", 0, weight(c), "weight with " + BLOCK);
            Weighted<SpawnSettings.SpawnEntry> entry = TestHelper.entryFor(
                    TestHelper.spawnList(c.world(), SpawnGroup.CREATURE, c.surface()), ModEntities.PEJELAGARTO);
            TestHelper.check(ctx, "G10-9", entry == null, "Pejelagarto is in the spawn list despite weight 0: " + TestHelper.describe(entry));
        });
    }

    /** G10-14: region data is per chunk in each dimension (the Nether here). */
    public void g10_14_other_dimensions(TestContext ctx) {
        ServerWorld nether = ctx.getWorld().getServer().getWorld(World.NETHER);
        TestHelper.check(ctx, "G10-14", nether != null, "no Nether in this world");
        Claim overworld = TestHelper.claimChunk(ctx.getWorld());
        try {
            inChunk(ctx, nether, c -> {
                c.set(new ChunkRegions(ISLAND, List.of(LONE)));
                TestHelper.checkEquals(ctx, "G10-14", new ChunkRegions(ISLAND, List.of(LONE)), c.regions(), "Nether chunk data");
                TestHelper.check(ctx, "G10-14", overworld.regions().isEmpty(), "an Overworld chunk got the Nether's data");
            });
        } finally {
            TestHelper.release(overworld);
        }
    }
    //endregion

    //region REGION MAP FILES AND COMMAND
    private static final Identifier OVERWORLD = World.OVERWORLD.getValue();
    private static final int MAP_Z = 5000;

    /** G10-31: the region map files are loaded: rows are inclusive, subregions stack, each dimension has its own file. */
    public void g10_31_map_file_loaded(TestContext ctx) {
        String step = "G10-31";
        RegionMap map = RegionSpawns.regionMap();
        TestHelper.checkEquals(ctx, step, new ChunkRegions(ISLAND, List.of()), map.get(OVERWORLD, 5000, MAP_Z), "chunk 5000 (first of the row)");
        TestHelper.checkEquals(ctx, step, new ChunkRegions(ISLAND, List.of(NEST)), map.get(OVERWORLD, 5001, MAP_Z), "chunk 5001 (region + subregion rows)");
        TestHelper.checkEquals(ctx, step, new ChunkRegions(ISLAND, List.of()), map.get(OVERWORLD, 5002, MAP_Z), "chunk 5002 (last of the row, toX is included)");
        TestHelper.checkEquals(ctx, step, new ChunkRegions(SEA, List.of()), map.get(OVERWORLD, 5003, MAP_Z), "chunk 5003 (another region)");
        TestHelper.checkEquals(ctx, step, ChunkRegions.EMPTY, map.get(OVERWORLD, 5005, MAP_Z), "chunk 5005 (not in any row)");
        TestHelper.checkEquals(ctx, step, new ChunkRegions(null, List.of(LONE)), map.get(OVERWORLD, 5000, MAP_Z + 1), "subregion without a region");
        TestHelper.checkEquals(ctx, step, new ChunkRegions(SEA, List.of(LAKE)), map.get(World.NETHER.getValue(), 5000, MAP_Z), "Nether file");
        TestHelper.checkEquals(ctx, step, ChunkRegions.EMPTY, map.get(World.NETHER.getValue(), 5001, MAP_Z), "Overworld rows don't reach the Nether");

        RegionSpawns.Resolved nest = RegionSpawns.resolve(ModEntities.PEJELAGARTO, map.get(OVERWORLD, 5001, MAP_Z));
        TestHelper.check(ctx, step, nest != null && nest.weight() == 50, "Pejelagarto on the file's nest chunk should resolve to 50, got "
                + (nest == null ? "nothing" : nest.weight()));
        ctx.complete();
    }

    /** G10-32: broken parts of the map files are reported; a chunk in two regions keeps the first one. */
    public void g10_32_map_file_warnings(TestContext ctx) {
        String step = "G10-32";
        List<String> warnings = RegionDataLoader.lastWarnings();
        TestHelper.check(ctx, step, warnings.stream().anyMatch(w -> w.contains("both region '" + ISLAND + "' and '" + SEA + "'")),
                "no warning for the chunk in two regions; warnings: " + warnings);
        TestHelper.checkEquals(ctx, step, new ChunkRegions(ISLAND, List.of()), RegionSpawns.regionMap().get(OVERWORLD, 5002, MAP_Z),
                "the chunk in two regions keeps the first");
        TestHelper.check(ctx, step, warnings.stream().anyMatch(w -> w.contains("is greater than toX")),
                "no warning for the row with fromX > toX; warnings: " + warnings);
        TestHelper.check(ctx, step, warnings.stream().anyMatch(w -> w.contains("must be [z, fromX, toX]")),
                "no warning for the row with two numbers; warnings: " + warnings);
        TestHelper.check(ctx, step, warnings.stream().anyMatch(w -> w.contains("tvctest_nowhere isn't in regions.json")),
                "no warning for the unknown id; warnings: " + warnings);
        TestHelper.check(ctx, step, warnings.stream().anyMatch(w -> w.contains("no_dimension") && w.contains("must be region_map/")),
                "no warning for the file outside a dimension folder; warnings: " + warnings);
        ctx.complete();
    }

    /** G10-33: only /tvcregion get is left (regions are painted in the Region Tool). */
    public void g10_33_only_get_command(TestContext ctx) {
        String step = "G10-33";
        CommandNode<ServerCommandSource> root = ctx.getWorld().getServer().getCommandManager().getDispatcher().getRoot();
        CommandNode<ServerCommandSource> tvcregion = root.getChild("tvcregion");
        TestHelper.check(ctx, step, tvcregion != null, "/tvcregion isn't registered");
        TestHelper.check(ctx, step, tvcregion.getChild("get") != null, "/tvcregion get is missing");
        for (String removed : List.of("set", "add", "remove", "clear")) {
            TestHelper.check(ctx, step, tvcregion.getChild(removed) == null, "/tvcregion " + removed + " still exists");
        }
        ctx.complete();
    }
    //endregion

    //region SPAWN LISTS (the mixin)
    /** G10-15: our creatures are in vanilla's spawn list only in matching chunks, with the resolved weight and group. */
    public void g10_15_spawn_list_only_in_tagged_chunks(TestContext ctx) {
        String step = "G10-15";
        CreatureDefinition<?> peje = PejelagartoEntity.DEFINITION;
        CreatureDefinition<?> draco = DracoPezEntity.DEFINITION;
        Claim untagged = TestHelper.claimChunk(ctx.getWorld());
        Claim sea = TestHelper.claimChunk(ctx.getWorld());
        try {
            inChunk(ctx, island -> {
                island.set(new ChunkRegions(ISLAND, List.of()));
                sea.set(new ChunkRegions(SEA, List.of()));

                Weighted<SpawnSettings.SpawnEntry> p = TestHelper.entryFor(TestHelper.spawnList(island.world(), SpawnGroup.CREATURE, island.surface()), ModEntities.PEJELAGARTO);
                TestHelper.checkEquals(ctx, step, "weight 20 group " + defaultMin(peje) + "-" + defaultMax(peje), TestHelper.describe(p), "Pejelagarto in a " + ISLAND + " chunk");

                Weighted<SpawnSettings.SpawnEntry> none = TestHelper.entryFor(TestHelper.spawnList(untagged.world(), SpawnGroup.CREATURE, untagged.surface()), ModEntities.PEJELAGARTO);
                TestHelper.check(ctx, step, none == null, "Pejelagarto in the spawn list of an untagged chunk: " + TestHelper.describe(none));

                Weighted<SpawnSettings.SpawnEntry> wrongGroup = TestHelper.entryFor(TestHelper.spawnList(island.world(), SpawnGroup.WATER_AMBIENT, island.surface()), ModEntities.DRACOPEZ);
                TestHelper.check(ctx, step, wrongGroup == null, "DracoPez in the water list of an island chunk: " + TestHelper.describe(wrongGroup));

                Weighted<SpawnSettings.SpawnEntry> d = TestHelper.entryFor(TestHelper.spawnList(sea.world(), SpawnGroup.WATER_AMBIENT, sea.surface()), ModEntities.DRACOPEZ);
                TestHelper.checkEquals(ctx, step, "weight 6 group " + defaultMin(draco) + "-" + defaultMax(draco), TestHelper.describe(d), "DracoPez in a " + SEA + " chunk");

                Weighted<SpawnSettings.SpawnEntry> pInSea = TestHelper.entryFor(TestHelper.spawnList(sea.world(), SpawnGroup.CREATURE, sea.surface()), ModEntities.PEJELAGARTO);
                TestHelper.check(ctx, step, pInSea == null, "Pejelagarto in the land list of a sea chunk: " + TestHelper.describe(pInSea));
            });
        } finally {
            TestHelper.release(untagged);
            TestHelper.release(sea);
        }
    }

    /** G10-16: a subregion works without a region (in the resolver and in the spawn list). */
    public void g10_16_subregion_without_region(TestContext ctx) {
        inChunk(ctx, c -> {
            c.set(new ChunkRegions(null, List.of(LONE)));
            TestHelper.checkEquals(ctx, "G10-16", 15, weight(c), "weight with only " + LONE);
            Weighted<SpawnSettings.SpawnEntry> p = TestHelper.entryFor(TestHelper.spawnList(c.world(), SpawnGroup.CREATURE, c.surface()), ModEntities.PEJELAGARTO);
            TestHelper.check(ctx, "G10-16", p != null && p.weight() == 15, "spawn list: " + TestHelper.describe(p));
        });
    }
    //endregion

    //region VARIANTS
    /** G10-19: a natural spawn takes its variant from the region entry (tvctest_desert lists only sand). */
    public void g10_19_natural_spawn_uses_entry_variants(TestContext ctx) {
        inChunk(ctx, c -> {
            c.set(new ChunkRegions(ISLAND, List.of(DESERT)));
            List<PejelagartoVariant> got = spawnVariants(c, SpawnReason.NATURAL, 12);
            TestHelper.check(ctx, "G10-19", got.stream().allMatch(v -> v == PejelagartoVariant.SAND),
                    "natural spawns in " + DESERT + " should all be sand, got " + got);
        });
    }

    /** G10-20: spawn eggs (and every non-natural spawn) still pick the variant by biome. */
    public void g10_20_spawn_egg_uses_biome(TestContext ctx) {
        inChunk(ctx, c -> {
            c.set(new ChunkRegions(ISLAND, List.of(DESERT)));
            RegistryKey<Biome> biome = c.world().getBiome(c.surface()).getKey().orElse(null);
            List<PejelagartoVariant> allowed = new ArrayList<>();
            for (PejelagartoVariant v : PejelagartoVariant.values()) {
                if (biome != null && v.data().canSpawnIn(biome)) allowed.add(v);
            }
            List<PejelagartoVariant> got = spawnVariants(c, SpawnReason.SPAWN_ITEM_USE, 12);
            if (!allowed.isEmpty()) {
                TestHelper.check(ctx, "G10-20", allowed.containsAll(got),
                        "spawn-egg variants in biome " + biome + " should be from " + allowed + ", got " + got);
            }
            TestHelper.check(ctx, "G10-20", allowed.contains(PejelagartoVariant.SAND) || !got.stream().allMatch(v -> v == PejelagartoVariant.SAND),
                    "spawn eggs used the region's variants (all sand) instead of the biome");
        });
    }

    private static List<PejelagartoVariant> spawnVariants(Claim c, SpawnReason reason, int count) {
        List<PejelagartoVariant> variants = new ArrayList<>();
        List<PejelagartoEntity> spawned = new ArrayList<>();
        try {
            for (int i = 0; i < count; i++) {
                PejelagartoEntity e = ModEntities.PEJELAGARTO.spawn(c.world(), c.surface().add(i % 4, 0, i / 4), reason);
                if (e != null) {
                    spawned.add(e);
                    variants.add(e.getVariant());
                }
            }
        } finally {
            spawned.forEach(e -> e.discard());
        }
        return variants;
    }
    //endregion

    //region DRACOPEZ DESPAWN (DespawnTrait)
    /** G10-23: a natural DracoPez may despawn like a vanilla fish (far from players). */
    public void g10_23_dracopez_natural_can_despawn(TestContext ctx) {
        DracoPezEntity fish = spawnDracoPez(ctx);
        try {
            TestHelper.check(ctx, "G10-23", !fish.cannotDespawn(), "a natural DracoPez can't despawn");
            TestHelper.check(ctx, "G10-23", fish.canImmediatelyDespawn(128.0 * 128.0), "a natural DracoPez 128 blocks away doesn't despawn immediately");
        } finally {
            fish.discard();
        }
        ctx.complete();
    }

    /** G10-24: a DracoPez let out of a bucket never despawns. */
    public void g10_24_dracopez_from_bucket_never_despawns(TestContext ctx) {
        DracoPezEntity fish = spawnDracoPez(ctx);
        try {
            fish.setFromBucket(true);
            TestHelper.check(ctx, "G10-24", fish.cannotDespawn(), "a DracoPez from a bucket can despawn");
            TestHelper.check(ctx, "G10-24", !fish.canImmediatelyDespawn(128.0 * 128.0), "a DracoPez from a bucket would despawn far away");
        } finally {
            fish.discard();
        }
        ctx.complete();
    }

    /** G10-25: a named DracoPez never despawns. */
    public void g10_25_dracopez_named_never_despawns(TestContext ctx) {
        DracoPezEntity fish = spawnDracoPez(ctx);
        try {
            fish.setCustomName(Text.literal("Keep"));
            TestHelper.check(ctx, "G10-25", fish.cannotDespawn(), "a named DracoPez can despawn");
        } finally {
            fish.discard();
        }
        ctx.complete();
    }

    /** G10-26: a bred (baby) DracoPez can despawn too, as in vanilla. */
    public void g10_26_dracopez_bred_can_despawn(TestContext ctx) {
        DracoPezEntity fish = spawnDracoPez(ctx);
        try {
            fish.setBreedingAge(-24000);
            TestHelper.check(ctx, "G10-26", fish.isBaby(), "setBreedingAge(-24000) didn't make a baby");
            TestHelper.check(ctx, "G10-26", fish.canImmediatelyDespawn(128.0 * 128.0), "a baby DracoPez 128 blocks away doesn't despawn");
        } finally {
            fish.discard();
        }
        ctx.complete();
    }

    private static DracoPezEntity spawnDracoPez(TestContext ctx) {
        DracoPezEntity fish = ctx.spawnEntity(ModEntities.DRACOPEZ, 1, 2, 1, SpawnReason.NATURAL);
        if (fish == null) {
            throw TestHelper.fail(ctx, "G10", "couldn't spawn a DracoPez");
        }
        return fish;
    }
    //endregion

    private static int weight(Claim c) {
        RegionSpawns.Resolved resolved = RegionSpawns.resolve(ModEntities.PEJELAGARTO, c.regions());
        return resolved == null ? -1 : resolved.weight();
    }
}
