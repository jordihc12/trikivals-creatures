package com.jordi.trikivalscreatures.regiontool.mca;

import com.jordi.trikivalscreatures.regiontool.nbt.NbtCompound;
import com.jordi.trikivalscreatures.regiontool.nbt.NbtIO;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.GZIPInputStream;
import java.util.zip.InflaterInputStream;

/**
 * Read access to one Anvil region file ({@code r.X.Z.mca}: 32 x 32 chunks).
 * Header: 1024 locations (3-byte sector offset + 1-byte sector count), then 1024 timestamps.
 * Each chunk: 4-byte length, 1-byte compression (1 gzip, 2 zlib, 3 none, 4 LZ4; +128 = stored in
 * {@code c.X.Z.mcc} next to the region file), then the NBT.
 */
public final class RegionFile {

    public static final int SECTOR = 4096;
    public static final int GZIP = 1, ZLIB = 2, NONE = 3, LZ4 = 4, EXTERNAL_FLAG = 128;
    private static final Pattern NAME = Pattern.compile("r\\.(-?\\d+)\\.(-?\\d+)\\.mca");

    public final Path path;
    public final int regionX, regionZ;
    private final int[] locations = new int[1024];
    private final int[] timestamps = new int[1024];

    private RegionFile(Path path, int rx, int rz) {
        this.path = path;
        this.regionX = rx;
        this.regionZ = rz;
    }

    /** Parses region coordinates from a file name like {@code r.-1.0.mca}; null if it doesn't match. */
    public static int[] coordsOf(String fileName) {
        Matcher m = NAME.matcher(fileName);
        return m.matches() ? new int[]{Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2))} : null;
    }

    public static RegionFile open(Path path) throws IOException {
        int[] c = coordsOf(path.getFileName().toString());
        if (c == null) throw new IOException("Not a region file name: " + path.getFileName());
        RegionFile r = new RegionFile(path, c[0], c[1]);
        long size = Files.size(path);
        if (size < 2 * SECTOR) {
            return r; // empty or truncated file: no chunks
        }
        try (DataInputStream in = new DataInputStream(new java.io.BufferedInputStream(Files.newInputStream(path), 2 * SECTOR))) {
            for (int i = 0; i < 1024; i++) r.locations[i] = in.readInt();
            for (int i = 0; i < 1024; i++) r.timestamps[i] = in.readInt();
        }
        return r;
    }

    /** Local chunk index (0..1023) for local coordinates 0..31. */
    public static int index(int localX, int localZ) {
        return (localX & 31) + (localZ & 31) * 32;
    }

    public boolean hasChunk(int localX, int localZ) {
        return locations[index(localX, localZ)] != 0;
    }

    public int timestamp(int localX, int localZ) {
        return timestamps[index(localX, localZ)];
    }

    /** The compression type byte as stored (including the external flag); -1 if there's no chunk. */
    public int compressionOf(RandomAccessFile raf, int localX, int localZ) throws IOException {
        int loc = locations[index(localX, localZ)];
        if (loc == 0) return -1;
        raf.seek((long) (loc >>> 8) * SECTOR + 4);
        return raf.readUnsignedByte();
    }

    /** Reads and decompresses one chunk's NBT. Returns null when the chunk doesn't exist. */
    public NbtCompound readChunk(RandomAccessFile raf, int localX, int localZ, Set<String> keepRootKeys) throws IOException {
        byte[] raw = readChunkBytes(raf, localX, localZ);
        if (raw == null) return null;
        return NbtIO.read(new DataInputStream(new ByteArrayInputStream(raw)), keepRootKeys);
    }

    /** Reads and decompresses one chunk into uncompressed NBT bytes; null when the chunk doesn't exist. */
    public byte[] readChunkBytes(RandomAccessFile raf, int localX, int localZ) throws IOException {
        int loc = locations[index(localX, localZ)];
        if (loc == 0) return null;
        long offset = (long) (loc >>> 8) * SECTOR;
        if (offset + 5 > raf.length()) return null;
        raf.seek(offset);
        int length = raf.readInt();
        int type = raf.readUnsignedByte();
        byte[] data;
        if ((type & EXTERNAL_FLAG) != 0) {
            int cx = regionX * 32 + (localX & 31), cz = regionZ * 32 + (localZ & 31);
            Path ext = path.resolveSibling("c." + cx + "." + cz + ".mcc");
            data = Files.readAllBytes(ext);
            type &= 0x7F;
        } else {
            if (length <= 1 || offset + 4 + length > raf.length()) return null;
            data = new byte[length - 1];
            raf.readFully(data);
        }
        return decompress(type, data);
    }

    public static byte[] decompress(int type, byte[] data) throws IOException {
        switch (type) {
            case GZIP: try (InputStream in = new GZIPInputStream(new ByteArrayInputStream(data))) { return in.readAllBytes(); }
            case ZLIB: try (InputStream in = new InflaterInputStream(new ByteArrayInputStream(data))) { return in.readAllBytes(); }
            case NONE: return data;
            case LZ4: return Lz4Block.decompress(data);
            default: throw new IOException("Unsupported chunk compression " + type);
        }
    }
}
