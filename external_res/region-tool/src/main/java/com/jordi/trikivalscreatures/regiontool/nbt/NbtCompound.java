package com.jordi.trikivalscreatures.regiontool.nbt;

import java.util.LinkedHashMap;

/**
 * An NBT compound. Values are plain Java objects, so the tag type is the Java type:
 * Byte, Short, Integer, Long, Float, Double, String, byte[], int[], long[], NbtList, NbtCompound.
 * Keeps the key order, so a chunk written back looks like the original.
 */
public class NbtCompound extends LinkedHashMap<String, Object> {

    public NbtCompound getCompound(String key) {
        Object v = get(key);
        return v instanceof NbtCompound c ? c : null;
    }

    public NbtList getList(String key) {
        Object v = get(key);
        return v instanceof NbtList l ? l : null;
    }

    public String getString(String key) {
        Object v = get(key);
        return v instanceof String s ? s : null;
    }

    public long[] getLongArray(String key) {
        Object v = get(key);
        return v instanceof long[] a ? a : null;
    }

    /** Any whole-number tag as a long; {@code fallback} when missing or not a number. */
    public long getLong(String key, long fallback) {
        Object v = get(key);
        if (v instanceof Byte || v instanceof Short || v instanceof Integer || v instanceof Long) {
            return ((Number) v).longValue();
        }
        return fallback;
    }

    public int getInt(String key, int fallback) {
        return (int) getLong(key, fallback);
    }
}
