package com.jordi.trikivalscreatures.test;

import com.jordi.trikivalscreatures.world.region.ChunkRegions;
import com.jordi.trikivalscreatures.world.region.RegionSpawns;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.server.command.ServerCommandSource;
import net.minecraft.server.world.ServerWorld;
import net.minecraft.test.GameTestException;
import net.minecraft.test.TestContext;
import net.minecraft.text.Text;
import net.minecraft.util.collection.Pool;
import net.minecraft.util.collection.Weighted;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkPos;
import net.minecraft.util.math.Vec3d;
import net.minecraft.world.Heightmap;
import net.minecraft.world.SpawnHelper;
import net.minecraft.world.biome.SpawnSettings;
import net.minecraft.world.chunk.WorldChunk;
import org.jetbrains.annotations.Nullable;

import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Shared helpers for the GameTests.
 * <ul>
 *     <li>Every test that touches region data gets its own chunk far away from everything ({@link #claimChunk}),
 *     so tests running at the same time never share a chunk. It's force-loaded and cleaned in {@code finally}.</li>
 *     <li>Failures start with the testing-guide step, e.g. {@code "G10-8: ..."}.</li>
 * </ul>
 */
public final class TestHelper {
    // Test chunks start at chunk x 4000 (block x 64000) and go along x, 2 chunks apart
    private static final int FIRST_CHUNK_X = 4000;
    private static final int CHUNK_Z = 4000;
    private static final AtomicInteger NEXT = new AtomicInteger();

    private TestHelper() {}

    /** A chunk claimed by one test. */
    public record Claim(ServerWorld world, WorldChunk chunk) {
        public ChunkPos pos() {
            return this.chunk.getPos();
        }

        /** Middle of the chunk, on top of the ground. */
        public BlockPos surface() {
            int x = this.pos().getCenterX();
            int z = this.pos().getCenterZ();
            return new BlockPos(x, this.world.getTopY(Heightmap.Type.MOTION_BLOCKING, x, z), z);
        }

        /** The chunk's region data, as spawning sees it (the region map). */
        public ChunkRegions regions() {
            return RegionSpawns.regionsAt(this.world, this.surface());
        }

        /** Tags the chunk in memory only ({@link RegionSpawns#setChunkForTesting}); the next /reload drops it. */
        public void set(ChunkRegions regions) {
            RegionSpawns.setChunkForTesting(this.world.getRegistryKey(), this.pos().x, this.pos().z, regions);
        }

        /** Runs a command (without the slash) as an op standing in this chunk. Errors go nowhere (silent). */
        public void command(String command) {
            BlockPos at = this.surface();
            ServerCommandSource source = this.world.getServer().getCommandSource()
                    .withWorld(this.world)
                    .withPosition(Vec3d.ofBottomCenter(at))
                    .withSilent();
            this.world.getServer().getCommandManager().parseAndExecute(source, command);
        }
    }

    /**
     * A fresh, force-loaded chunk with no region data. Release it in a {@code finally} block
     * ({@link #release}), so it's cleaned even when the test fails.
     */
    public static Claim claimChunk(ServerWorld world) {
        int x = FIRST_CHUNK_X + 2 * NEXT.getAndIncrement();
        world.setChunkForced(x, CHUNK_Z, true);
        WorldChunk chunk = world.getChunk(x, CHUNK_Z);
        Claim claim = new Claim(world, chunk);
        claim.set(ChunkRegions.EMPTY);
        return claim;
    }

    /** Cleans a claimed chunk: region data removed, no longer force-loaded. */
    public static void release(Claim claim) {
        claim.set(ChunkRegions.EMPTY);
        ChunkPos pos = claim.pos();
        claim.world().setChunkForced(pos.x, pos.z, false);
    }

    /** Fails the test with the guide step in front: "G10-8: message". */
    public static GameTestException fail(TestContext ctx, String step, String message) {
        return ctx.createError(Text.literal(step + ": " + message));
    }

    public static void check(TestContext ctx, String step, boolean condition, String message) {
        if (!condition) {
            throw fail(ctx, step, message);
        }
    }

    public static void checkEquals(TestContext ctx, String step, Object expected, Object actual, String what) {
        if (!java.util.Objects.equals(expected, actual)) {
            throw fail(ctx, step, what + ": expected " + expected + ", got " + actual);
        }
    }

    //region SPAWN LIST
    private static volatile @Nullable Method getSpawnEntries;

    /**
     * Vanilla's private {@code SpawnHelper.getSpawnEntries(world, structures, generator, group, pos, biome)}, the
     * method our {@code SpawnHelperMixin} changes. Found by its parameter types, so it works with Yarn names (dev)
     * and intermediary names (Prism) alike.
     */
    @SuppressWarnings("unchecked")
    public static Pool<SpawnSettings.SpawnEntry> spawnList(ServerWorld world, SpawnGroup group, BlockPos pos) {
        try {
            Method method = getSpawnEntries;
            if (method == null) {
                for (Method m : SpawnHelper.class.getDeclaredMethods()) {
                    Class<?>[] p = m.getParameterTypes();
                    if (Modifier.isStatic(m.getModifiers()) && m.getReturnType() == Pool.class && p.length == 6
                            && p[0] == ServerWorld.class && p[3] == SpawnGroup.class && p[4] == BlockPos.class) {
                        m.setAccessible(true);
                        method = m;
                        break;
                    }
                }
                if (method == null) {
                    throw new IllegalStateException("SpawnHelper.getSpawnEntries not found (Minecraft changed?)");
                }
                getSpawnEntries = method;
            }
            return (Pool<SpawnSettings.SpawnEntry>) method.invoke(null, world, world.getStructureAccessor(),
                    world.getChunkManager().getChunkGenerator(), group, pos, null);
        } catch (ReflectiveOperationException e) {
            throw new IllegalStateException("can't call SpawnHelper.getSpawnEntries", e);
        }
    }

    /** The entry for a creature in a spawn list, or null. */
    public static @Nullable Weighted<SpawnSettings.SpawnEntry> entryFor(Pool<SpawnSettings.SpawnEntry> list, EntityType<?> type) {
        for (Weighted<SpawnSettings.SpawnEntry> weighted : list.getEntries()) {
            if (weighted.value().type() == type) {
                return weighted;
            }
        }
        return null;
    }

    /** "type weight W group A-B" or "none", for messages. */
    public static String describe(@Nullable Weighted<SpawnSettings.SpawnEntry> entry) {
        if (entry == null) return "none";
        return "weight " + entry.weight() + " group " + entry.value().minGroupSize() + "-" + entry.value().maxGroupSize();
    }
    //endregion
}
