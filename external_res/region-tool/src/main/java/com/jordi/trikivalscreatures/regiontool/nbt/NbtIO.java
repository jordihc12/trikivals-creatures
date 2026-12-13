package com.jordi.trikivalscreatures.regiontool.nbt;

import java.io.DataInput;
import java.io.DataOutput;
import java.io.IOException;
import java.util.Set;

/** Reads and writes uncompressed, big-endian NBT (the format inside chunks and level.dat). */
public final class NbtIO {

    public static final byte END = 0, BYTE = 1, SHORT = 2, INT = 3, LONG = 4, FLOAT = 5, DOUBLE = 6,
            BYTE_ARRAY = 7, STRING = 8, LIST = 9, COMPOUND = 10, INT_ARRAY = 11, LONG_ARRAY = 12;

    private NbtIO() {
    }

    /** Reads a named root compound (the name is dropped). */
    public static NbtCompound read(DataInput in) throws IOException {
        return read(in, null);
    }

    /**
     * Reads a named root compound, keeping only the root keys in {@code keepRootKeys}
     * (the others are skipped without building objects). {@code null} keeps everything.
     */
    public static NbtCompound read(DataInput in, Set<String> keepRootKeys) throws IOException {
        byte type = in.readByte();
        if (type != COMPOUND) {
            throw new IOException("Root tag is not a compound (type " + type + ")");
        }
        in.readUTF();
        return readCompound(in, keepRootKeys);
    }

    private static NbtCompound readCompound(DataInput in, Set<String> keep) throws IOException {
        NbtCompound c = new NbtCompound();
        while (true) {
            byte type = in.readByte();
            if (type == END) {
                return c;
            }
            String name = in.readUTF();
            if (keep == null || keep.contains(name)) {
                c.put(name, readPayload(in, type));
            } else {
                skipPayload(in, type);
            }
        }
    }

    private static Object readPayload(DataInput in, byte type) throws IOException {
        switch (type) {
            case BYTE: return in.readByte();
            case SHORT: return in.readShort();
            case INT: return in.readInt();
            case LONG: return in.readLong();
            case FLOAT: return in.readFloat();
            case DOUBLE: return in.readDouble();
            case BYTE_ARRAY: {
                byte[] a = new byte[in.readInt()];
                in.readFully(a);
                return a;
            }
            case STRING: return in.readUTF();
            case LIST: {
                byte et = in.readByte();
                int n = in.readInt();
                NbtList l = new NbtList(et);
                l.ensureCapacity(Math.max(0, n));
                for (int i = 0; i < n; i++) {
                    l.add(readPayload(in, et));
                }
                return l;
            }
            case COMPOUND: return readCompound(in, null);
            case INT_ARRAY: {
                int[] a = new int[in.readInt()];
                for (int i = 0; i < a.length; i++) a[i] = in.readInt();
                return a;
            }
            case LONG_ARRAY: {
                long[] a = new long[in.readInt()];
                for (int i = 0; i < a.length; i++) a[i] = in.readLong();
                return a;
            }
            default: throw new IOException("Unknown NBT tag type " + type);
        }
    }

    private static void skipPayload(DataInput in, byte type) throws IOException {
        switch (type) {
            case BYTE: in.skipBytes(1); break;
            case SHORT: in.skipBytes(2); break;
            case INT: case FLOAT: in.skipBytes(4); break;
            case LONG: case DOUBLE: in.skipBytes(8); break;
            case BYTE_ARRAY: skipFully(in, in.readInt()); break;
            case STRING: skipFully(in, in.readUnsignedShort()); break;
            case LIST: {
                byte et = in.readByte();
                int n = in.readInt();
                for (int i = 0; i < n; i++) skipPayload(in, et);
                break;
            }
            case COMPOUND:
                while (true) {
                    byte t = in.readByte();
                    if (t == END) break;
                    skipFully(in, in.readUnsignedShort());
                    skipPayload(in, t);
                }
                break;
            case INT_ARRAY: skipFully(in, in.readInt() * 4L); break;
            case LONG_ARRAY: skipFully(in, in.readInt() * 8L); break;
            default: throw new IOException("Unknown NBT tag type " + type);
        }
    }

    private static void skipFully(DataInput in, long n) throws IOException {
        while (n > 0) {
            int s = in.skipBytes((int) Math.min(n, Integer.MAX_VALUE));
            if (s <= 0) throw new IOException("Unexpected end of NBT data");
            n -= s;
        }
    }

    /** Writes {@code root} as a named root compound with an empty name. */
    public static void write(DataOutput out, NbtCompound root) throws IOException {
        out.writeByte(COMPOUND);
        out.writeUTF("");
        writePayload(out, root);
    }

    public static byte typeOf(Object v) {
        if (v instanceof Byte) return BYTE;
        if (v instanceof Short) return SHORT;
        if (v instanceof Integer) return INT;
        if (v instanceof Long) return LONG;
        if (v instanceof Float) return FLOAT;
        if (v instanceof Double) return DOUBLE;
        if (v instanceof byte[]) return BYTE_ARRAY;
        if (v instanceof String) return STRING;
        if (v instanceof NbtList) return LIST;
        if (v instanceof NbtCompound) return COMPOUND;
        if (v instanceof int[]) return INT_ARRAY;
        if (v instanceof long[]) return LONG_ARRAY;
        throw new IllegalArgumentException("Not an NBT value: " + (v == null ? "null" : v.getClass()));
    }

    private static void writePayload(DataOutput out, Object v) throws IOException {
        switch (typeOf(v)) {
            case BYTE: out.writeByte((Byte) v); break;
            case SHORT: out.writeShort((Short) v); break;
            case INT: out.writeInt((Integer) v); break;
            case LONG: out.writeLong((Long) v); break;
            case FLOAT: out.writeFloat((Float) v); break;
            case DOUBLE: out.writeDouble((Double) v); break;
            case BYTE_ARRAY: {
                byte[] a = (byte[]) v;
                out.writeInt(a.length);
                out.write(a);
                break;
            }
            case STRING: out.writeUTF((String) v); break;
            case LIST: {
                NbtList l = (NbtList) v;
                byte et = l.isEmpty() ? l.elementType : typeOf(l.get(0));
                out.writeByte(l.isEmpty() && et == 0 ? END : et);
                out.writeInt(l.size());
                for (Object o : l) writePayload(out, o);
                break;
            }
            case COMPOUND: {
                for (var e : ((NbtCompound) v).entrySet()) {
                    out.writeByte(typeOf(e.getValue()));
                    out.writeUTF(e.getKey());
                    writePayload(out, e.getValue());
                }
                out.writeByte(END);
                break;
            }
            case INT_ARRAY: {
                int[] a = (int[]) v;
                out.writeInt(a.length);
                for (int x : a) out.writeInt(x);
                break;
            }
            case LONG_ARRAY: {
                long[] a = (long[]) v;
                out.writeInt(a.length);
                for (long x : a) out.writeLong(x);
                break;
            }
            default: throw new IllegalStateException();
        }
    }
}
