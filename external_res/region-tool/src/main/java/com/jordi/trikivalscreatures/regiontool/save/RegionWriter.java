package com.jordi.trikivalscreatures.regiontool.save;

import com.jordi.trikivalscreatures.regiontool.mca.RegionFile;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtCompound;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtIO;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtList;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.GZIPOutputStream;

/**
 * Writes region data into one region file (claude/region-tool.md, step 3, "Writing chunks"). Each changed chunk is
 * read as it is on disk now, only {@code fabric:attachments -> trikivals-creatures:regions} is replaced, and it's
 * written back with its own compression (LZ4 chunks are written back as zlib: Minecraft reads every type in any
 * file). Untouched chunks keep their exact bytes. The new file is written next to the old one and swapped in.
 */
public final class RegionWriter {

    private static final int SECTOR = RegionFile.SECTOR;
    /** Minecraft moves a chunk to its own .mcc file when it needs more sectors than this. */
    private static final int MAX_SECTORS = 255;

    private RegionWriter() {
    }

    /** The external file of a chunk (absolute chunk coordinates), next to the region file. */
    public static Path externalFile(Path mca, int chunkX, int chunkZ) {
        return mca.resolveSibling("c." + chunkX + "." + chunkZ + ".mcc");
    }

    /**
     * Rewrites {@code mca} with new tags for some chunks (local index 0..1023 -> tags). Chunks that don't exist in the
     * file are skipped (only generated chunks can be painted).
     */
    public static void write(Path mca, int regionX, int regionZ, Map<Integer, ChunkTags> changes) throws IOException {
        byte[] file = Files.readAllBytes(mca);
        if (file.length < 2 * SECTOR) throw new IOException("Region file too short: " + mca.getFileName());
        ByteBuffer head = ByteBuffer.wrap(file, 0, 2 * SECTOR);
        int[] loc = new int[1024], ts = new int[1024];
        for (int i = 0; i < 1024; i++) loc[i] = head.getInt();
        for (int i = 0; i < 1024; i++) ts[i] = head.getInt();

        ByteArrayOutputStream body = new ByteArrayOutputStream(file.length);
        int[] newLoc = new int[1024], newTs = Arrays.copyOf(ts, 1024);
        int sector = 2;
        int now = (int) (System.currentTimeMillis() / 1000);
        List<Path> deleteAfter = new ArrayList<>();
        for (int i = 0; i < 1024; i++) {
            if (loc[i] == 0) continue;
            int offset = (loc[i] >>> 8) * SECTOR, count = loc[i] & 0xFF;
            if (offset < 2 * SECTOR || (long) offset + (long) count * SECTOR > file.length + SECTOR) {
                throw new IOException("Broken chunk entry " + i + " in " + mca.getFileName());
            }
            byte[] record;
            ChunkTags tags = changes.get(i);
            if (tags == null) {
                // untouched: the same sectors, byte for byte
                int end = Math.min(file.length, offset + count * SECTOR);
                record = Arrays.copyOfRange(file, offset, end);
            } else {
                int length = ByteBuffer.wrap(file, offset, 4).getInt();
                int type = file[offset + 4] & 0xFF;
                int cx = regionX * 32 + (i & 31), cz = regionZ * 32 + (i >> 5);
                Path ext = externalFile(mca, cx, cz);
                byte[] stored;
                if ((type & RegionFile.EXTERNAL_FLAG) != 0) {
                    stored = Files.readAllBytes(ext);
                    type &= 0x7F;
                } else {
                    stored = Arrays.copyOfRange(file, offset + 5, offset + 4 + length);
                }
                NbtCompound root = NbtIO.read(new DataInputStream(new ByteArrayInputStream(RegionFile.decompress(type, stored))));
                apply(root, tags);
                ByteArrayOutputStream nbt = new ByteArrayOutputStream();
                NbtIO.write(new DataOutputStream(nbt), root);
                int outType = type == RegionFile.LZ4 ? RegionFile.ZLIB : type;
                byte[] packed = compress(outType, nbt.toByteArray());
                if (5 + packed.length > MAX_SECTORS * SECTOR) {
                    Path tmp = ext.resolveSibling(ext.getFileName() + ".tvc-tmp");
                    Files.write(tmp, packed);
                    Backups.move(tmp, ext);
                    record = ByteBuffer.allocate(5).putInt(1).put((byte) (outType | RegionFile.EXTERNAL_FLAG)).array();
                } else {
                    record = ByteBuffer.allocate(5 + packed.length).putInt(packed.length + 1).put((byte) outType).put(packed).array();
                    if (Files.exists(ext)) deleteAfter.add(ext);
                }
                newTs[i] = now;
            }
            int sectors = (record.length + SECTOR - 1) / SECTOR;
            body.write(record);
            body.write(new byte[sectors * SECTOR - record.length]);
            newLoc[i] = sector << 8 | sectors;
            sector += sectors;
        }
        ByteBuffer out = ByteBuffer.allocate(2 * SECTOR);
        for (int i = 0; i < 1024; i++) out.putInt(newLoc[i]);
        for (int i = 0; i < 1024; i++) out.putInt(newTs[i]);
        Path tmp = mca.resolveSibling(mca.getFileName() + ".tvc-tmp");
        try (OutputStream o = Files.newOutputStream(tmp)) {
            o.write(out.array());
            body.writeTo(o);
        }
        Backups.move(tmp, mca);
        for (Path p : deleteAfter) Files.deleteIfExists(p);
    }

    /** Puts the tags into a chunk's root: replaces our attachment, removes it (and an empty attachments tag) when empty. */
    public static void apply(NbtCompound root, ChunkTags tags) {
        NbtCompound att = root.getCompound(ChunkTags.ATTACHMENTS);
        if (tags.isEmpty()) {
            if (att != null) {
                att.remove(ChunkTags.ATTACHMENT_ID);
                if (att.isEmpty()) root.remove(ChunkTags.ATTACHMENTS);
            }
            return;
        }
        if (att == null) {
            att = new NbtCompound();
            root.put(ChunkTags.ATTACHMENTS, att);
        }
        NbtCompound data = new NbtCompound();
        if (tags.region() != null) data.put("region", tags.region());
        if (!tags.subregions().isEmpty()) {
            NbtList list = new NbtList(NbtIO.STRING);
            list.addAll(tags.subregions());
            data.put("subregions", list);
        }
        att.put(ChunkTags.ATTACHMENT_ID, data);
    }

    static byte[] compress(int type, byte[] data) throws IOException {
        ByteArrayOutputStream bo = new ByteArrayOutputStream(data.length / 3 + 64);
        switch (type) {
            case RegionFile.GZIP -> {
                try (GZIPOutputStream g = new GZIPOutputStream(bo)) {
                    g.write(data);
                }
            }
            case RegionFile.ZLIB -> {
                try (DeflaterOutputStream z = new DeflaterOutputStream(bo)) {
                    z.write(data);
                }
            }
            case RegionFile.NONE -> bo.write(data);
            default -> throw new IOException("Can't write chunk compression " + type);
        }
        return bo.toByteArray();
    }
}
