package com.jordi.trikivalscreatures.world.region;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.minecraft.util.Identifier;
import net.minecraft.util.math.BlockPos;
import net.minecraft.util.math.ChunkSectionPos;
import net.minecraft.world.WorldView;
import net.minecraft.world.chunk.Chunk;
import net.minecraft.world.chunk.ChunkStatus;
import org.jetbrains.annotations.Nullable;

/**
 * The persistent chunk attachment that holds a chunk's {@link ChunkRegions}.
 * Not synced to clients (nothing client side needs it yet).
 */
public final class RegionAttachments {
    public static final Identifier REGIONS_ID = Identifier.of(TrikiValsCreatures.MOD_ID, "regions");

    public static final AttachmentType<ChunkRegions> REGIONS = AttachmentRegistry.create(REGIONS_ID,
            builder -> builder.persistent(ChunkRegions.CODEC));

    private RegionAttachments() {}

    /** Loads the class (registers the attachment type). Call once from the mod initializer. */
    public static void register() {
        TrikiValsCreatures.LOGGER.info("Registered chunk attachment {}", REGIONS_ID);
    }

    /** Region data of a chunk; {@link ChunkRegions#EMPTY} when it has none. */
    public static ChunkRegions get(Chunk chunk) {
        ChunkRegions regions = chunk.getAttached(REGIONS);
        return regions == null ? ChunkRegions.EMPTY : regions;
    }

    /** Saves new region data on a chunk (empty data removes the attachment). Marks the chunk for saving. */
    public static void set(Chunk chunk, ChunkRegions regions) {
        if (regions.isEmpty()) {
            chunk.removeAttached(REGIONS);
        } else {
            chunk.setAttached(REGIONS, regions);
        }
    }

    /** Region data of the chunk at a block position, without loading it; EMPTY if the chunk isn't loaded. */
    public static ChunkRegions at(WorldView world, BlockPos pos) {
        @Nullable Chunk chunk = world.getChunk(ChunkSectionPos.getSectionCoord(pos.getX()),
                ChunkSectionPos.getSectionCoord(pos.getZ()), ChunkStatus.EMPTY, false);
        return chunk == null ? ChunkRegions.EMPTY : get(chunk);
    }
}
