package com.jordi.trikivalscreatures.test.session;

import com.jordi.trikivalscreatures.entity.ModEntities;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoEntity;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoVariant;
import com.jordi.trikivalscreatures.world.region.ChunkRegions;
import com.jordi.trikivalscreatures.world.region.RegionAttachments;
import net.minecraft.entity.Entity;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.util.math.ChunkPos;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Region Spawning scenes: real natural spawning in the session world (superflat, around the origin), with counts
 * checked automatically and a screenshot each. They use the test-only data of tvc-tests.jar ({@code tvctest_*}).
 * <ul>
 *     <li><b>Land</b> (G10-17/18/19): 16 chunks east tagged tvctest_island + tvctest_desert (Pejelagarto weight 30,
 *     variants sand), 16 chunks west left untagged. Time sped up in rounds of 2000 ticks; vanilla animals are
 *     removed between rounds so they don't fill the mob cap. Checks where each Pejelagarto <b>first appeared</b>
 *     ({@link SpawnWatcher}).</li>
 *     <li><b>Water</b> (G10-21, G10-23/24/25): an 80x80 pool, west part tagged tvctest_sea + tvctest_lake, the rest
 *     untagged; then three DracoPez 80 blocks away (plain, from a bucket, named) to see which despawn.</li>
 * </ul>
 * The world is a fresh copy each launch; in manual mode ({@code /tvctest run region}) use a throwaway world.
 */
public final class RegionScenes {
    private static final String PRESET = "region";
    private static final String PEJE = "trikivals-creatures:pejelagarto";
    private static final String DRACO = "trikivals-creatures:dracopez";

    // Land scene: tagged chunks x 2..5, z -2..1 (blocks x 32..95), untagged chunks x -6..-3
    private static final int LAND_TAGGED_MIN_X = 2, LAND_TAGGED_MAX_X = 5;
    private static final int LAND_UNTAGGED_MIN_X = -6, LAND_UNTAGGED_MAX_X = -3;
    private static final int LAND_MIN_Z = -2, LAND_MAX_Z = 1;
    private static final int LAND_ROUNDS = 12;

    // Water scene: pool chunks x -3..1, z 3..7 (blocks x -48..31, z 48..127); tagged chunks x -3..-2
    private static final int POOL_MIN_X = -3, POOL_MAX_X = 1, POOL_MIN_Z = 3, POOL_MAX_Z = 7;
    private static final int POOL_TAGGED_MAX_X = -2;

    private RegionScenes() {}

    //region LAND
    public static Step land() {
        ScriptStep s = ScriptStep.of(PRESET, "g10_17_18_19 land spawning", 900)
                .server(server -> {
                    SpawnWatcher.start(Set.of(ModEntities.PEJELAGARTO));
                    SessionContext.commands(server,
                            "gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false",
                            "time set noon", "weather clear", "gamemode creative @a", "tp @a 0.5 -60 0.5 0 0",
                            "kill @e[type=!player]");
                    tagChunks(server, LAND_TAGGED_MIN_X, LAND_TAGGED_MAX_X, LAND_MIN_Z, LAND_MAX_Z,
                            "tvcregion set tvctest_island tvctest_desert");
                    tagChunks(server, LAND_UNTAGGED_MIN_X, LAND_UNTAGGED_MAX_X, LAND_MIN_Z, LAND_MAX_Z, "tvcregion clear");
                    // The commands above went through /tvcregion: check they really tagged the chunks
                    ChunkRegions corner = RegionAttachments.get(server.getOverworld().getChunk(LAND_TAGGED_MIN_X, LAND_MIN_Z));
                    if (!corner.equals(new ChunkRegions("tvctest_island", List.of("tvctest_desert")))) {
                        throw new IllegalStateException("tagging with /tvcregion didn't work, chunk data: " + corner);
                    }
                })
                .commands("gamerule spawn_mobs true");
        for (int round = 0; round < LAND_ROUNDS; round++) {
            s.commands("tick sprint 2000")
                    .waitTicks(2)
                    .waitUntil(c -> !c.server().getTickManager().isSprinting())
                    // vanilla animals fill the mob cap and would stop all spawning: remove them every round
                    .commands("kill @e[type=!player,type=!" + PEJE + "]");
        }
        s.commands("gamerule spawn_mobs false")
                .server(server -> landChecks(server, sessionReport(server)))
                .client(RegionScenes::screenshotView)
                // spectator: hovers where it's put (a creative player would fall to the ground before the shot)
                .commands("effect give @e[type=" + PEJE + "] minecraft:glowing 120 0 true", "gamemode spectator @a",
                        "tp @a 64.5 -20 0.5 -90 90")
                .waitTicks(80)
                .screenshot("g10_18_land_spawning")
                .commands("gamemode creative @a")
                .client(c -> c.client.options.hudHidden = false)
                .always(server -> {
                    SpawnWatcher.stop();
                    SessionContext.commands(server, "gamerule spawn_mobs false", "kill @e[type=!player]", "gamemode creative @a",
                            "tp @a 0.5 -60 0.5 0 0");
                    tagChunks(server, LAND_TAGGED_MIN_X, LAND_TAGGED_MAX_X, LAND_MIN_Z, LAND_MAX_Z, "tvcregion clear");
                });
        return s;
    }

    private static void landChecks(MinecraftServer server, SessionReport report) {
        ServerWorld world = server.getOverworld();
        int inTagged = 0;
        List<String> outside = new ArrayList<>();
        Map<PejelagartoVariant, Integer> variants = new HashMap<>();
        for (SpawnWatcher.Sighting s : SpawnWatcher.sightings()) {
            ChunkPos chunk = new ChunkPos(s.firstPos());
            if (inBox(chunk, LAND_TAGGED_MIN_X, LAND_TAGGED_MAX_X, LAND_MIN_Z, LAND_MAX_Z)) {
                inTagged++;
                Entity entity = world.getEntity(s.uuid());
                if (entity instanceof PejelagartoEntity peje) {
                    variants.merge(peje.getVariant(), 1, Integer::sum);
                }
            } else {
                outside.add(s.firstPos().toShortString());
            }
        }
        report.check(PRESET, "g10_17 no spawns outside tagged chunks", "G10-17", outside.isEmpty(),
                outside.isEmpty() ? "" : outside.size() + " Pejelagarto(s) first seen outside the tagged chunks, at " + outside);
        report.check(PRESET, "g10_18 spawns in tagged chunks", "G10-18", inTagged > 0,
                inTagged + " Pejelagarto(s) spawned in the 16 tagged chunks in " + (LAND_ROUNDS * 2000) + " ticks"
                        + (inTagged == 0 ? " (natural spawning is random: rerun once before treating it as a bug)" : ""));
        boolean allSand = variants.keySet().stream().allMatch(v -> v == PejelagartoVariant.SAND);
        report.check(PRESET, "g10_19 natural variants from the entry", "G10-19", allSand && !variants.isEmpty(),
                variants.isEmpty() ? "no living Pejelagarto from the tagged chunks to check" : "variants of the ones still alive: " + variants);
    }
    //endregion

    //region WATER
    public static Step water() {
        int x1 = POOL_MIN_X * 16, x2 = POOL_MAX_X * 16 + 15, z1 = POOL_MIN_Z * 16, z2 = POOL_MAX_Z * 16 + 15;
        int centerX = (x1 + x2) / 2, centerZ = (z1 + z2) / 2;
        String stand = centerX + ".5 -58 " + centerZ + ".5";
        // 80 blocks east of the player: past the 64-block "despawn at once" range of water creatures
        String far = (centerX + 80) + " -60 " + centerZ;
        return ScriptStep.of(PRESET, "g10_21_23_24_25 water spawning and despawn", 600)
                .server(server -> {
                    SessionContext.commands(server,
                            "gamerule spawn_mobs false", "kill @e[type=!player]",
                            "fill " + x1 + " -62 " + z1 + " " + x2 + " -60 " + z2 + " minecraft:water",
                            "setblock " + centerX + " -59 " + centerZ + " minecraft:glass",
                            "tp @a " + stand + " 0 0");
                    tagChunks(server, POOL_MIN_X, POOL_TAGGED_MAX_X, POOL_MIN_Z, POOL_MAX_Z, "tvcregion set tvctest_sea tvctest_lake");
                    tagChunks(server, POOL_TAGGED_MAX_X + 1, POOL_MAX_X, POOL_MIN_Z, POOL_MAX_Z, "tvcregion clear");
                    SpawnWatcher.start(Set.of(ModEntities.DRACOPEZ));
                })
                .commands("gamerule spawn_mobs true", "tick sprint 6000")
                .waitTicks(2)
                .waitUntil(c -> !c.server().getTickManager().isSprinting())
                .commands("gamerule spawn_mobs false")
                .server(server -> waterChecks(server, sessionReport(server)))
                .client(RegionScenes::screenshotView)
                .commands("effect give @e[type=" + DRACO + "] minecraft:glowing 120 0 true", "gamemode spectator @a",
                        "tp @a " + centerX + ".5 -25 " + centerZ + ".5 0 90")
                .waitTicks(80)
                .screenshot("g10_21_water_spawning")
                .commands("gamemode creative @a")
                .client(c -> c.client.options.hudHidden = false)
                // Despawn in practice: three DracoPez 80 blocks from the player
                .commands("tp @a " + stand + " 0 0", "kill @e[type=" + DRACO + "]",
                        "summon " + DRACO + " " + far + " {Tags:[\"tvc_plain\"]}",
                        "summon " + DRACO + " " + far + " {Tags:[\"tvc_bucket\"],FromBucket:1b}",
                        "summon " + DRACO + " " + far + " {Tags:[\"tvc_named\"],CustomName:\"Keep\"}")
                .waitTicks(60)
                .server(server -> despawnChecks(server, sessionReport(server)))
                .always(server -> {
                    SpawnWatcher.stop();
                    SessionContext.commands(server, "gamerule spawn_mobs false", "kill @e[type=!player]", "gamemode creative @a",
                            "setblock " + centerX + " -59 " + centerZ + " minecraft:air", "tp @a 0.5 -60 0.5 0 0");
                    tagChunks(server, POOL_MIN_X, POOL_MAX_X, POOL_MIN_Z, POOL_MAX_Z, "tvcregion clear");
                });
    }

    private static void waterChecks(MinecraftServer server, SessionReport report) {
        int inTagged = 0;
        List<String> outside = new ArrayList<>();
        for (SpawnWatcher.Sighting s : SpawnWatcher.sightings()) {
            ChunkPos chunk = new ChunkPos(s.firstPos());
            if (inBox(chunk, POOL_MIN_X, POOL_TAGGED_MAX_X, POOL_MIN_Z, POOL_MAX_Z)) {
                inTagged++;
            } else {
                outside.add(s.firstPos().toShortString());
            }
        }
        report.check(PRESET, "g10_21 DracoPez spawn in tagged water only", "G10-21", inTagged > 0 && outside.isEmpty(),
                inTagged + " spawned in the tagged part of the pool, " + outside.size() + " in the untagged part"
                        + (outside.isEmpty() ? "" : " at " + outside)
                        + (inTagged == 0 ? " (natural spawning is random: rerun once before treating it as a bug)" : ""));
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

    //region HELPERS
    /**
     * Client settings for a screenshot from high up: HUD hidden, and Entity Distance at its maximum (500%), because
     * at the default Minecraft doesn't draw small mobs far away (a Pejelagarto disappears beyond ~23 blocks).
     */
    private static void screenshotView(SessionContext c) {
        c.client.options.hudHidden = true;
        c.client.options.getEntityDistanceScaling().setValue(5.0);
    }

    /** Runs a /tvcregion command standing in each chunk of the box (so the real command path is used). */
    private static void tagChunks(MinecraftServer server, int minX, int maxX, int minZ, int maxZ, String command) {
        for (int cx = minX; cx <= maxX; cx++) {
            for (int cz = minZ; cz <= maxZ; cz++) {
                SessionContext.commands(server, "execute positioned " + (cx * 16 + 8) + " -60 " + (cz * 16 + 8) + " run " + command);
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
