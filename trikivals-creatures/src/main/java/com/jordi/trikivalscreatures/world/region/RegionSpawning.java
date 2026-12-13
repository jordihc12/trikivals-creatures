package com.jordi.trikivalscreatures.world.region;

import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.minecraft.resource.ResourceType;

/**
 * Sets up region spawning: the chunk attachment, the data loader (server start and {@code /reload}), the
 * {@code /tvcregion} command and the creature file for the Region Tool ({@link RegionToolExport}). The spawning itself is done by {@code mixin.SpawnHelperMixin}.
 * Full design: {@code claude/region-spawning.md} in the project.
 */
public final class RegionSpawning {
    private RegionSpawning() {}

    /** Call once from the mod initializer. */
    public static void register() {
        RegionAttachments.register();
        ResourceLoader.get(ResourceType.SERVER_DATA).registerReloader(RegionDataLoader.ID, new RegionDataLoader());
        CommandRegistrationCallback.EVENT.register((dispatcher, registryAccess, environment) ->
                RegionCommand.register(dispatcher));
        RegionToolExport.register();
    }
}
