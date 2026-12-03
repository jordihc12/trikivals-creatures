package com.jordi.trikivalscreatures.screen;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.entity.core.trait.storage.MountStorageScreenHandler;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.resource.featuretoggle.FeatureFlags;
import net.minecraft.screen.ScreenHandlerType;
import net.minecraft.util.Identifier;

/**
 * Screen types of the mod. Mount storage has one type per page height (1 to 6 rows of 9 slots), like vanilla's
 * chest types, so the client knows how many slots to build without extra networking.
 */
public final class ModScreenHandlers {
    private ModScreenHandlers() {}

    private static final ScreenHandlerType<MountStorageScreenHandler>[] MOUNT_STORAGE = createMountStorage();

    @SuppressWarnings("unchecked")
    private static ScreenHandlerType<MountStorageScreenHandler>[] createMountStorage() {
        ScreenHandlerType<MountStorageScreenHandler>[] types = new ScreenHandlerType[MountStorageScreenHandler.MAX_ROWS];
        for (int i = 0; i < types.length; i++) {
            final int rows = i + 1;
            types[i] = Registry.register(Registries.SCREEN_HANDLER,
                    Identifier.of(TrikiValsCreatures.MOD_ID, "mount_storage_9x" + rows),
                    new ScreenHandlerType<>((syncId, playerInventory) ->
                            MountStorageScreenHandler.forClient(rows, syncId, playerInventory), FeatureFlags.VANILLA_FEATURES));
        }
        return types;
    }

    /** Mount storage type for pages of {@code rows} rows (1-6). */
    public static ScreenHandlerType<MountStorageScreenHandler> mountStorage(int rows) {
        return MOUNT_STORAGE[rows - 1];
    }

    /** All mount storage types (client screen registration). */
    public static ScreenHandlerType<MountStorageScreenHandler>[] mountStorageTypes() {
        return MOUNT_STORAGE.clone();
    }

    public static void registerScreenHandlers() {
        TrikiValsCreatures.LOGGER.info("Registering screen handlers for " + TrikiValsCreatures.MOD_ID);
    }
}
