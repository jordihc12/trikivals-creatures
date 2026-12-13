package com.jordi.trikivalscreatures.regiontool.mca;

import java.io.ByteArrayOutputStream;
import java.io.IOException;

/**
 * Decoder for the "LZ4Block" stream format (lz4-java's LZ4BlockOutputStream), which Minecraft uses for
 * chunk compression type 4. Each block: magic "LZ4Block", token (method | level), compressed length,
 * decompressed length, checksum (all little-endian ints), then the block data. A block with a
 * decompressed length of 0 ends the stream. The checksum isn't verified.
 */
public final class Lz4Block {

    private static final byte[] MAGIC = "LZ4Block".getBytes(java.nio.charset.StandardCharsets.US_ASCII);
    private static final int METHOD_RAW = 0x10, METHOD_LZ4 = 0x20;

    private Lz4Block() {
    }

    public static byte[] decompress(byte[] in) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream(in.length * 3);
        int p = 0;
        while (p + 21 <= in.length) {
            for (int i = 0; i < 8; i++) {
                if (in[p + i] != MAGIC[i]) throw new IOException("Bad LZ4Block magic");
            }
            int token = in[p + 8] & 0xFF;
            int compLen = le32(in, p + 9);
            int decompLen = le32(in, p + 13);
            p += 21;
            if (decompLen == 0) break;
            int method = token & 0xF0;
            if (method == METHOD_RAW) {
                out.write(in, p, compLen);
            } else if (method == METHOD_LZ4) {
                byte[] block = new byte[decompLen];
                decodeBlock(in, p, compLen, block);
                out.write(block, 0, decompLen);
            } else {
                throw new IOException("Unknown LZ4Block method " + method);
            }
            p += compLen;
        }
        return out.toByteArray();
    }

    private static int le32(byte[] b, int p) {
        return (b[p] & 0xFF) | (b[p + 1] & 0xFF) << 8 | (b[p + 2] & 0xFF) << 16 | (b[p + 3] & 0xFF) << 24;
    }

    /** Raw LZ4 block decompression into {@code dst} (its length is the exact decompressed size). */
    static void decodeBlock(byte[] src, int sp, int len, byte[] dst) throws IOException {
        int end = sp + len, dp = 0;
        while (sp < end) {
            int token = src[sp++] & 0xFF;
            int lit = token >>> 4;
            if (lit == 15) {
                int b;
                do { b = src[sp++] & 0xFF; lit += b; } while (b == 255);
            }
            System.arraycopy(src, sp, dst, dp, lit);
            sp += lit;
            dp += lit;
            if (sp >= end) break;
            int offset = (src[sp] & 0xFF) | (src[sp + 1] & 0xFF) << 8;
            sp += 2;
            if (offset == 0 || offset > dp) throw new IOException("Bad LZ4 offset");
            int ml = token & 0x0F;
            if (ml == 15) {
                int b;
                do { b = src[sp++] & 0xFF; ml += b; } while (b == 255);
            }
            ml += 4;
            int from = dp - offset;
            for (int i = 0; i < ml; i++) dst[dp++] = dst[from + i];
        }
        if (dp != dst.length) throw new IOException("LZ4 block size mismatch");
    }
}
