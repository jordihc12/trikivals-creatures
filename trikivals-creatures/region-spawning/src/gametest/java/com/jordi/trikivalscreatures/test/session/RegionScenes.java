package com.jordi.trikivalscreatures.test.session;

import com.jordi.trikivalscreatures.entity.ModEntities;
import com.jordi.trikivalscreatures.entity.core.CreatureDefinition;
import com.jordi.trikivalscreatures.entity.core.CreatureHost;
import com.jordi.trikivalscreatures.entity.core.CreatureRegistry;
import com.jordi.trikivalscreatures.entity.core.trait.CreatureVariant;
import com.jordi.trikivalscreatures.entity.core.trait.variants.VariantTrait;
import com.jordi.trikivalsregionspawning.region.ChunkRegions;
import com.jordi.trikivalsregionspawning.region.RegionSpawnEntry;
import com.jordi.trikivalsregionspawning.region.RegionSpawns;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.world.World;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;

/**
 * Region Spawning scenes: real natural spawning in the session world (superflat, around the origin), with counts
 * checked automatically and a screenshot each.
 * <ul>
 *     <li><b>Spawning</b>, one scene per creature with natural spawns (or the ones asked for with
 *     {@code -Creatures}): the scene creates its own test subregion <b>from code</b>
 *     ({@code tvctest_spawn_<creature>}, weight {@value #TEST_WEIGHT}, one variant if it has any), so a new creature
 *     needs no test data. Land or water comes from its spawn group. Checks where each one <b>first appeared</b>
 *     ({@link SpawnWatcher}): never outside the tagged chunks (G10-17 land / G10-21 water), at least once inside
 *     (G10-18 / G10-21), with the entry's variant (G10-19).
 *     <ul>
 *         <li>Land: 48 chunks east tagged, 32 chunks west left untagged. Time sped up in rounds of 400 ticks (one
 *         spawn attempt each); mobs are removed between rounds so they don't fill the mob cap.</li>
 *         <li>Water: an 80x80 pool, 3 deep, west part tagged, the rest untagged.</li>
 *     </ul></li>
 *     <li><b>DracoPez despawn</b> (G10-23/24/25): three DracoPez 80 blocks away (plain, from a bucket, named).</li>
 * </ul>
 * A creature that needs other ground than grass, or deeper water, needs its own scene setup.
 * The world is a fresh copy each launch; in manual mode ({@code /tvctest run region}) use a throwaway world.
 */
public final class RegionScenes {
    private static final String PRESET = "region";
    private static final String DRACO = "trikivals-creatures:dracopez";
    private static final int TEST_WEIGHT = 1000;

    // Land: tagged chunks x 1..6, z -4..3 (blocks x 16..111), untagged chunks x -6..-3. All within 128 blocks of
    // the player, further out nothing spawns
    private static final int LAND_TAGGED_MIN_X = 1, LAND_TAGGED_MAX_X = 6;
    private static final int LAND_UNTAGGED_MIN_X = -6, LAND_UNTAGGED_MAX_X = -3;
    private static final int LAND_MIN_Z = -4, LAND_MAX_Z = 3;
    // Animals get one spawn attempt every 400 ticks: one attempt per round, then the mob cap is emptied. In the
    // last rounds the tested creature is kept, so there are some in the screenshot
    private static final int LAND_ROUNDS = 60, LAND_ROUND_TICKS = 400, LAND_KEEP_ROUNDS = 5;

    // Water: pool chunks x -3..1, z 3..7 (blocks x -48..31, z 48..127); tagged chunks x -3..-2
    private static final int POOL_MIN_X = -3, POOL_MAX_X = 1, POOL_MIN_Z = 3, POOL_MAX_Z = 7;
    private static final int POOL_TAGGED_MAX_X = -2;
    private static final int WATER_TICKS = 6000;

    private RegionScenes() {}

    //region WHICH CREATURES
    /**
     * The scenes for these creature names (id path, e.g. "pejelagarto"; empty = every creature with natural spawns),
     * plus the DracoPez despawn scene when DracoPez is one of them.
     */
    public static List<Step> forCreatures(List<String> names) {
        List<Step> steps = new ArrayList<>();
        List<EntityType<?>> types = new ArrayList<>();
        if (names.isEmpty()) {
            types.addAll(CreatureRegistry.naturalSpawners());
        } else {
            for (String name : names) {
                EntityType<?> type = find(name);
                if (type == null) {
                    steps.add(report(name, SessionReport.Result.FAIL, "not a creature with natural spawning (known: "
                            + CreatureRegistry.naturalSpawners().stream().map(RegionScenes::name).collect(Collectors.joining(", ")) + ")"));
                } else if (!types.contains(type)) {
                    types.add(type);
                }
            }
        }
        for (EntityType<?> type : types) {
            SpawnGroup group = type.getSpawnGroup();
            if (group == SpawnGroup.CREATURE) {
                steps.add(land(type));
            } else if (group == SpawnGroup.WATER_CREATURE || group == SpawnGroup.WATER_AMBIENT
                    || group == SpawnGroup.UNDERGROUND_WATER_CREATURE) {
                steps.add(water(type));
            } else {
                steps.add(report(name(type), SessionReport.Result.SKIP, "no spawning scene for the group " + group.getName()));
            }
        }
        if (types.contains(ModEntities.DRACOPEZ)) {
            steps.add(despawn());
        }
        return steps;
    }

    /** The creature with natural spawns called {@code name} ("pejelagarto" or its full id), or null. */
    public static EntityType<?> find(String name) {
        return CreatureRegistry.naturalSpawners().stream()
                .filter(type -> name(type).equals(name) || id(type).equals(name))
                .findFirst().orElse(null);
    }

    private static String id(EntityType<?> type) {
        return Registries.ENTITY_TYPE.getId(type).toString();
    }

    private static String name(EntityType<?> type) {
        return Registries.ENTITY_TYPE.getId(type).getPath();
    }

    private static Step report(String creature, SessionReport.Result result, String message) {
        return ScriptStep.of(PRESET, "spawning " + creature, 30)
                .server(server -> sessionReport(server).add(PRESET, "scene", creature + ": spawning", "G10-18", result, 0, message));
    }
    //endregion

    //region TEST REGION
    /** The test region of one creature's scene, created from code, and what was seen spawning with it. */
    private static final class TestRegion {
        final EntityType<?> type;
        final String creature;
        final String subregion;
        /** The one variant the entry lists, or null for a creature without variants. */
        final String variant;
        final Map<UUID, String> variants = new HashMap<>();
        private List<RegionSpawnEntry> previous;

        TestRegion(EntityType<?> type) {
            this.type = type;
            this.creature = name(type);
            this.subregion = "tvctest_spawn_" + this.creature;
            CreatureDefinition<?> definition = CreatureRegistry.findDefinition(type);
            List<String> names = definition == null ? null : VariantTrait.variantNamesOf(definition);
            // the second variant: the first is usually the default, which would pass even if the entry was ignored
            this.variant = names == null || names.isEmpty() ? null : names.get(Math.min(1, names.size() - 1));
        }

        ChunkRegions chunk() {
            return new ChunkRegions(null, List.of(this.subregion));
        }

        void create() {
            List<RegionSpawnEntry> entries = new ArrayList<>(RegionSpawns.entriesOf(this.type));
            entries.add(new RegionSpawnEntry(null, this.subregion, TEST_WEIGHT, 0, 0,
                    this.variant == null ? List.of() : List.of(this.variant)));
            this.previous = RegionSpawns.setEntriesForTesting(this.type, entries);
        }

        void remove() {
            if (this.previous != null) {
                RegionSpawns.setEntriesForTesting(this.type, this.previous);
            }
        }

        /** Notes the variants of the living ones that first appeared in a tagged chunk. */
        void noteVariants(MinecraftServer server, java.util.function.Predicate<ChunkPos> tagged) {
            ServerWorld world = server.getOverworld();
            for (SpawnWatcher.Sighting s : SpawnWatcher.sightings()) {
                if (tagged.test(new ChunkPos(s.firstPos())) && world.getEntity(s.uuid()) instanceof CreatureHost host) {
                    host.traits().find(VariantTrait.class)
                            .ifPresent(trait -> this.variants.put(s.uuid(), ((CreatureVariant) trait.getVariant()).asString()));
                }
            }
        }

        void checkVariants(SessionReport report) {
            String check = this.creature + ": natural variants from the entry";
            if (this.variant == null) {
                report.add(PRESET, "scene", check, "G10-19", SessionReport.Result.SKIP, 0, "this creature has no variants");
                return;
            }
            boolean ok = !this.variants.isEmpty() && this.variants.values().stream().allMatch(this.variant::equals);
            report.check(PRESET, check, "G10-19", ok, this.variants.isEmpty()
                    ? "no living one from the tagged chunks to check"
                    : "entry lists " + this.variant + ", spawned: " + this.variants.values().stream()
                            .collect(Collectors.groupingBy(v -> v, Collectors.counting())));
        }
    }

    /** Sightings split into the number inside the tagged chunks and the positions outside them. */
    private record Count(int inside, List<String> outside) {
        static Count of(java.util.function.Predicate<ChunkPos> tagged) {
            int inside = 0;
            List<String> outside = new ArrayList<>();
            for (SpawnWatcher.Sighting s : SpawnWatcher.sightings()) {
                if (tagged.test(new ChunkPos(s.firstPos()))) {
                    inside++;
                } else {
                    outside.add(s.firstPos().toShortString());
                }
            }
            return new Count(inside, outside);
        }
    }

    private static void spawnChecks(SessionReport report, TestRegion region, java.util.function.Predicate<ChunkPos> tagged,
                                    String outsideStep, String insideStep, int ticks) {
        Count count = Count.of(tagged);
        String outsideCheck = region.creature + ": no spawns outside tagged chunks";
        if (count.inside() == 0 && count.outside().isEmpty()) {
            report.add(PRESET, "scene", outsideCheck, outsideStep, SessionReport.Result.SKIP, 0,
                    "nothing spawned anywhere, so nothing to check");
        } else {
            report.check(PRESET, outsideCheck, outsideStep, count.outside().isEmpty(), count.outside().isEmpty() ? ""
                    : count.outside().size() + " first seen outside the tagged chunks, at " + count.outside());
        }
        report.check(PRESET, region.creature + ": spawns in tagged chunks", insideStep, count.inside() > 0,
                count.inside() + " spawned in the tagged chunks in " + ticks + " ticks"
                        + (count.inside() == 0 ? " (expected dozens: treat it as a bug, or the creature needs other ground or water)" : ""));
        region.checkVariants(report);
    }
    //endregion

    //region LAND
    private static Step land(EntityType<?> type) {
        TestRegion region = new TestRegion(type);
        java.util.function.Predicate<ChunkPos> tagged =
                chunk -> inBox(chunk, LAND_TAGGED_MIN_X, LAND_TAGGED_MAX_X, LAND_MIN_Z, LAND_MAX_Z);
        String creature = id(type);
        ScriptStep s = ScriptStep.of(PRESET, "spawning " + region.creature + " (land)", 900)
                .server(server -> {
                    region.create();
                    SpawnWatcher.start(Set.of(type));
                    SessionContext.commands(server,
                            "gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false",
                            "time set noon", "weather clear", "gamemode creative @a", "tp @a 0.5 -60 0.5 0 0",
                            "kill @e[type=!player]");
                    tagChunks(LAND_TAGGED_MIN_X, LAND_TAGGED_MAX_X, LAND_MIN_Z, LAND_MAX_Z, region.chunk());
                    tagChunks(LAND_UNTAGGED_MIN_X, LAND_UNTAGGED_MAX_X, LAND_MIN_Z, LAND_MAX_Z, ChunkRegions.EMPTY);
                })
                .commands("gamerule spawn_mobs true");
        for (int round = 0; round < LAND_ROUNDS; round++) {
            s.commands("tick sprint " + LAND_ROUND_TICKS)
                    .waitTicks(2)
                    .waitUntil(c -> !c.server().getTickManager().isSprinting())
                    .server(server -> region.noteVariants(server, tagged))
                    .commands(round < LAND_ROUNDS - LAND_KEEP_ROUNDS
                            ? "kill @e[type=!player]" : "kill @e[type=!player,type=!" + creature + "]");
        }
        s.commands("gamerule spawn_mobs false")
                .server(server -> spawnChecks(sessionReport(server), region, tagged, "G10-17", "G10-18",
                        LAND_ROUNDS * LAND_ROUND_TICKS))
                .client(RegionScenes::screenshotView)
                // spectator: hovers where it's put (a creative player would fall to the ground before the shot)
                .commands("effect give @e[type=" + creature + "] minecraft:glowing 120 0 true", "gamemode spectator @a",
                        "tp @a 64.5 -20 0.5 -90 90")
                .waitTicks(80)
                .screenshot("spawn_" + region.creature)
                .commands("gamemode creative @a")
                .client(c -> c.client.options.hudHidden = false)
                .always(server -> {
                    SpawnWatcher.stop();
                    region.remove();
                    SessionContext.commands(server, "gamerule spawn_mobs false", "kill @e[type=!player]", "gamemode creative @a",
                            "tp @a 0.5 -60 0.5 0 0");
                    tagChunks(LAND_TAGGED_MIN_X, LAND_TAGGED_MAX_X, LAND_MIN_Z, LAND_MAX_Z, ChunkRegions.EMPTY);
                });
        return s;
    }
    //endregion

    //region WATER
    private static Step water(EntityType<?> type) {
        TestRegion region = new TestRegion(type);
        java.util.function.Predicate<ChunkPos> tagged =
                chunk -> inBox(chunk, POOL_MIN_X, POOL_TAGGED_MAX_X, POOL_MIN_Z, POOL_MAX_Z);
        String creature = id(type);
        int x1 = POOL_MIN_X * 16, x2 = POOL_MAX_X * 16 + 15, z1 = POOL_MIN_Z * 16, z2 = POOL_MAX_Z * 16 + 15;
        int centerX = (x1 + x2) / 2, centerZ = (z1 + z2) / 2;
        String stand = centerX + ".5 -58 " + centerZ + ".5";
        return ScriptStep.of(PRESET, "spawning " + region.creature + " (water)", 600)
                .server(server -> {
                    region.create();
                    SessionContext.commands(server,
                            "gamerule spawn_mobs false", "kill @e[type=!player]",
                            "fill " + x1 + " -62 " + z1 + " " + x2 + " -60 " + z2 + " minecraft:water",
                            "setblock " + centerX + " -59 " + centerZ + " minecraft:glass",
                            "tp @a " + stand + " 0 0");
                    tagChunks(POOL_MIN_X, POOL_TAGGED_MAX_X, POOL_MIN_Z, POOL_MAX_Z, region.chunk());
                    tagChunks(POOL_TAGGED_MAX_X + 1, POOL_MAX_X, POOL_MIN_Z, POOL_MAX_Z, ChunkRegions.EMPTY);
                    SpawnWatcher.start(Set.of(type));
                })
                .commands("gamerule spawn_mobs true", "tick sprint " + WATER_TICKS)
                .waitTicks(2)
                .waitUntil(c -> !c.server().getTickManager().isSprinting())
                .commands("gamerule spawn_mobs false")
                .server(server -> {
                    region.noteVariants(server, tagged);
                    spawnChecks(sessionReport(server), region, tagged, "G10-21", "G10-21", WATER_TICKS);
                })
                .client(RegionScenes::screenshotView)
                .commands("effect give @e[type=" + creature + "] minecraft:glowing 120 0 true", "gamemode spectator @a",
                        "tp @a " + centerX + ".5 -25 " + centerZ + ".5 0 90")
                .waitTicks(80)
                .screenshot("spawn_" + region.creature)
                .commands("gamemode creative @a")
                .client(c -> c.client.options.hudHidden = false)
                .always(server -> {
                    SpawnWatcher.stop();
                    region.remove();
                    SessionContext.commands(server, "gamerule spawn_mobs false", "kill @e[type=!player]", "gamemode creative @a",
                            "setblock " + centerX + " -59 " + centerZ + " minecraft:air", "tp @a 0.5 -60 0.5 0 0");
                    tagChunks(POOL_MIN_X, POOL_MAX_X, POOL_MIN_Z, POOL_MAX_Z, ChunkRegions.EMPTY);
                });
    }
    //endregion

    //region DRACOPEZ DESPAWN
    private static Step despawn() {
        // 80 blocks east of the player: past the 64-block "despawn at once" range of water creatures
        String far = "80 -60 0";
        return ScriptStep.of(PRESET, "g10_23_24_25 DracoPez despawn", 120)
                .commands("gamerule spawn_mobs false", "gamemode creative @a", "tp @a 0.5 -60 0.5 0 0", "kill @e[type=!player]")
                .waitTicks(20)
                .commands("summon " + DRACO + " " + far + " {Tags:[\"tvc_plain\"]}",
                        "summon " + DRACO + " " + far + " {Tags:[\"tvc_bucket\"],FromBucket:1b}",
                        "summon " + DRACO + " " + far + " {Tags:[\"tvc_named\"],CustomName:\"Keep\"}")
                .waitTicks(60)
                .server(server -> despawnChecks(server, sessionReport(server)))
                .always(server -> SessionContext.commands(server, "kill @e[type=!player]"));
    }

    private static void despawnChecks(MinecraftServer server, SessionReport report) {
        ServerWorld world = server.getOverworld();
        boolean plain = false, bucket = false, named = false;
        for (Entity e : world.iterateEntities()) {
            if (e.getType() != ModEntities.DRACOPEZ || !e.isAlive()) continue;
            Set<String> tags = e.getCommandTags();
            plain |= tags.contains("tvc_plain");
            bucket |= tags.contains("tvc_bucket");
            named |= tags.contains("tvc_named");
        }
        report.check(PRESET, "g10_23 plain DracoPez despawns far away", "G10-23", !plain,
                plain ? "the plain DracoPez 80 blocks away is still there after 3 s" : "");
        report.check(PRESET, "g10_24 bucket DracoPez stays", "G10-24", bucket,
                bucket ? "" : "the DracoPez with FromBucket:1b despawned");
        report.check(PRESET, "g10_25 named DracoPez stays", "G10-25", named,
                named ? "" : "the named DracoPez despawned");
    }
    //endregion

    //endregion

    //region HELPERS
    /**
     * Client settings for a screenshot from high up: HUD hidden, and Entity Distance at its maximum (500%), because
     * at the default Minecraft doesn't draw small mobs far away (a Pejelagarto disappears beyond ~23 blocks).
     */
    private static void screenshotView(SessionContext c) {
        c.client.options.hudHidden = true;
        c.client.options.getEntityDistanceScaling().setValue(5.0);
    }

    /**
     * Tags every Overworld chunk of the box in memory (empty data clears them). The region map normally comes from the
     * Region Tool's data pack; the next /reload drops these test tags.
     */
    private static void tagChunks(int minX, int maxX, int minZ, int maxZ, ChunkRegions regions) {
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                RegionSpawns.setChunkForTesting(World.OVERWORLD, cx, cz, regions);
            }
        }
    }

    private static boolean inBox(ChunkPos chunk, int minX, int maxX, int minZ, int maxZ) {
        return chunk.x >= minX && chunk.x <= maxX && chunk.z >= minZ && chunk.z <= maxZ;
    }

    /** The report of the running session (scenes run on the server thread, so they reach it through the runner). */
    private static SessionReport sessionReport(MinecraftServer server) {
        return SessionRunner.currentReport();
    }
    //endregion
}
