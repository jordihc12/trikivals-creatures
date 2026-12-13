package com.jordi.trikivalscreatures.regiontool.nbt;

import java.util.ArrayList;

/**
 * An NBT list. {@link #elementType} is the NBT tag id of the elements (kept even when the list is
 * empty, so an empty list is written back with the same type).
 */
public class NbtList extends ArrayList<Object> {

    public byte elementType;

    public NbtList(byte elementType) {
        this.elementType = elementType;
    }

    public NbtCompound getCompound(int index) {
        Object v = get(index);
        return v instanceof NbtCompound c ? c : null;
    }
}
