package com.jordi.trikivalscreatures.items;

import net.minecraft.item.Item;

/**
 * Storage upgrade for StorageMountTrait creatures: right click a creature with storage attached to add
 * {@link #pages()} pages. Refused (never partly applied) if it would go over the creature's max pages.
 * Upgrades drop when the storage is removed or the creature dies.
 */
public class StorageUpgradeItem extends Item {
    private final int pages;

    public StorageUpgradeItem(int pages, Item.Settings settings) {
        super(settings);
        this.pages = Math.max(1, pages);
    }

    /** Pages this upgrade adds. */
    public int pages() {
        return this.pages;
    }
}
