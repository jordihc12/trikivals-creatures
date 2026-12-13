package com.jordi.trikivalscreatures.regiontool.world;

import com.jordi.trikivalscreatures.regiontool.nbt.NbtCompound;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtList;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;

/**
 * The region data of one chunk, as the mod stores it (claude/region-spawning.md, "Chunk data format"):
 * chunk root -> "fabric:attachments" -> "trikivals-creatures:regions" -> { region, subregions }.
 *
 * @param region     region id, or null
 * @param subregions subregion ids (no duplicates, in stored order), never null
 */
public record ChunkTags(String region, List<String> subregions) {

    public static final String ATTACHMENTS = "fabric:attachments";
    public static final String ATTACHMENT_ID = "trikivals-creatures:regions";
    public static final ChunkTags EMPTY = new ChunkTags(null, List.of());

    public ChunkTags {
        subregions = subregions == null ? List.of() : List.copyOf(new LinkedHashSet<>(subregions));
    }

    public boolean isEmpty() {
        return region == null && subregions.isEmpty();
    }

    /** Reads the tags from a chunk's root compound; {@link #EMPTY} when it has none. */
    public static ChunkTags fromChunk(NbtCompound chunk) {
        if (chunk == null) return EMPTY;
        NbtCompound att = chunk.getCompound(ATTACHMENTS);
        if (att == null) return EMPTY;
        NbtCompound data = att.getCompound(ATTACHMENT_ID);
        if (data == null) return EMPTY;
        String region = data.getString("region");
        List<String> subs = new ArrayList<>();
        NbtList list = data.getList("subregions");
        if (list != null) {
            for (Object o : list) {
                if (o instanceof String s) subs.add(s);
            }
        }
        return new ChunkTags(region, Collections.unmodifiableList(subs));
    }
}
