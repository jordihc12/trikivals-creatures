package com.jordi.trikivalscreatures.test;

import com.jordi.trikivalscreatures.entity.ModEntities;
import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.dracopez.DracoPezEntity;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoEntity;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoVariant;
import com.jordi.trikivalscreatures.test.TestHelper.Claim;
import com.jordi.trikivalscreatures.world.region.ChunkRegions;
import com.jordi.trikivalscreatures.world.region.RegionAttachments;
import com.jordi.trikivalscreatures.world.region.RegionDataLoader;
import com.jordi.trikivalscreatures.world.region.RegionSpawns;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.entity.SpawnReason;
import net.minecraft.registry.RegistryKey;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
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
 * </ul>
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

    //region DATA AND COMMANDS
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
        inChunk(ctx, c -> {
            TestHelper.check(ctx, "G10-4", c.regions().isEmpty(), "fresh chunk has data: " + c.regions());
            TestHelper.check(ctx, "G10-4", !c.chunk().hasAttached(RegionAttachments.REGIONS), "fresh chunk has the attachment");
        });
    }

    /** G10-6: /tvcregion set writes the region and subregions on the chunk you stand in. */
    public void g10_06_set_command(TestContext ctx) {
        inChunk(ctx, c -> {
            c.command("tvcregion set " + ISLAND + " " + NEST + " " + DESERT);
            TestHelper.checkEquals(ctx, "G10-6", new ChunkRegions(ISLAND, List.of(NEST, DESERT)), c.regions(), "chunk data after set");
            c.command("tvcregion set " + SEA);
            TestHelper.checkEquals(ctx, "G10-6", new ChunkRegions(SEA, List.of()), c.regions(), "set replaces everything");
        });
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

    /** G10-8: removing / adding subregions; the highest subregion weight counts. */
    public void g10_08_highest_subregion_wins(TestContext ctx) {
        inChunk(ctx, c -> {
            String step = "G10-8";
            c.command("tvcregion set " + ISLAND + " " + NEST + " " + DESERT);
            TestHelper.checkEquals(ctx, step, 50, weight(c), "nest (50) and desert (30)");
            c.command("tvcregion remove " + NEST);
            TestHelper.checkEquals(ctx, step, new ChunkRegions(ISLAND, List.of(DESERT)), c.regions(), "chunk data after remove");
            TestHelper.checkEquals(ctx, step, 30, weight(c), "desert only");
            c.command("tvcregion add " + BLOCK);
            TestHelper.checkEquals(ctx, step, new ChunkRegions(ISLAND, List.of(DESERT, BLOCK)), c.regions(), "chunk data after add");
            TestHelper.checkEquals(ctx, step, 30, weight(c), "desert (30) beats block (0)");
        });
    }

    /** G10-9: a weight-0 subregion stops spawning inside a region (also in the real spawn list). */
    public void g10_09_weight_zero_blocks(TestContext ctx) {
        inChunk(ctx, c -> {
            c.command("tvcregion set " + ISLAND + " " + BLOCK);
            TestHelper.checkEquals(ctx, "G10-9", 0, weight(c), "weight with " + BLOCK);
            Weighted<SpawnSettings.SpawnEntry> entry = TestHelper.entryFor(
                    TestHelper.spawnList(c.world(), SpawnGroup.CREATURE, c.surface()), ModEntities.PEJELAGARTO);
            TestHelper.check(ctx, "G10-9", entry == null, "Pejelagarto is in the spawn list despite weight 0: " + TestHelper.describe(entry));
        });
    }

    /** G10-10: ids that aren't in regions.json are refused and nothing changes. */
    public void g10_10_unknown_ids_refused(TestContext ctx) {
        inChunk(ctx, c -> {
            c.command("tvcregion set " + ISLAND + " " + NEST);
            ChunkRegions before = c.regions();
            c.command("tvcregion set tvctest_narnia");
            c.command("tvcregion set " + ISLAND + " tvctest_narnia");
            c.command("tvcregion add tvctest_narnia");
            TestHelper.checkEquals(ctx, "G10-10", before, c.regions(), "chunk data after commands with unknown ids");
        });
    }

    /** G10-11: adding a subregion twice and removing one the chunk doesn't have are refused. */
    public void g10_11_add_twice_remove_missing(TestContext ctx) {
        inChunk(ctx, c -> {
            c.command("tvcregion set " + ISLAND + " " + NEST);
            c.command("tvcregion add " + NEST);
            TestHelper.checkEquals(ctx, "G10-11", List.of(NEST), c.regions().subregions(), "subregions after adding nest twice");
            c.command("tvcregion remove " + LAKE);
            TestHelper.checkEquals(ctx, "G10-11", new ChunkRegions(ISLAND, List.of(NEST)), c.regions(), "chunk data after removing a missing subregion");
        });
    }

    /** G10-12: /tvcregion clear removes everything (the attachment itself too). */
    public void g10_12_clear(TestContext ctx) {
        inChunk(ctx, c -> {
            c.command("tvcregion set " + ISLAND + " " + NEST);
            c.command("tvcregion clear");
            TestHelper.check(ctx, "G10-12", c.regions().isEmpty(), "data after clear: " + c.regions());
            TestHelper.check(ctx, "G10-12", !c.chunk().hasAttached(RegionAttachments.REGIONS), "attachment still there after clear");
        });
    }

    /** G10-14: region data is per chunk in each dimension (the Nether here). */
    public void g10_14_other_dimensions(TestContext ctx) {
        ServerWorld nether = ctx.getWorld().getServer().getWorld(World.NETHER);
        TestHelper.check(ctx, "G10-14", nether != null, "no Nether in this world");
        Claim overworld = TestHelper.claimChunk(ctx.getWorld());
        try {
            inChunk(ctx, nether, c -> {
                c.command("tvcregion set " + ISLAND + " " + LONE);
                TestHelper.checkEquals(ctx, "G10-14", new ChunkRegions(ISLAND, List.of(LONE)), c.regions(), "Nether chunk data");
                TestHelper.check(ctx, "G10-14", overworld.regions().isEmpty(), "an Overworld chunk got the Nether's data");
            });
        } finally {
            TestHelper.release(overworld);
        }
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
