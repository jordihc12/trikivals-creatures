package com.jordi.trikivalscreatures;

import com.jordi.trikivalscreatures.client.tint.DracoPezFinsTintSource;
import com.jordi.trikivalscreatures.datagen.properties.PejelagartoVariantProperty;
import com.jordi.trikivalscreatures.entity.dracopez.render.DracoPezModel;
import com.jordi.trikivalscreatures.entity.dracopez.render.DracoPezRenderer;
import com.jordi.trikivalscreatures.entity.ModEntities;
import com.jordi.trikivalscreatures.entity.palgaster.render.PalgasterRenderer;
import com.jordi.trikivalscreatures.client.input.ModKeyBindings;
import com.jordi.trikivalscreatures.client.model.ModModelLayers;
import com.jordi.trikivalscreatures.entity.pejelagarto.render.PejelagartoModel;
import com.jordi.trikivalscreatures.entity.pejelagarto.render.PejelagartoRenderer;
import com.jordi.trikivalscreatures.entity.pejelagarto.spit.PejelagartoSpitEntityRenderer;
import com.jordi.trikivalscreatures.client.screen.MountStorageScreen;
import com.jordi.trikivalscreatures.screen.ModScreenHandlers;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.gui.screen.ingame.HandledScreens;
import net.fabricmc.fabric.api.client.rendering.v1.EntityModelLayerRegistry;
import net.minecraft.client.render.entity.EntityRendererFactories;
import net.minecraft.client.render.item.property.select.SelectProperties;
import net.minecraft.util.Identifier;

public class TrikiValsCreaturesClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
        SelectProperties.ID_MAPPER.put(Identifier.of(TrikiValsCreatures.MOD_ID, "pejelagarto_variant"), PejelagartoVariantProperty.TYPE);

        EntityRendererFactories.register(ModEntities.PEJELAGARTO, PejelagartoRenderer::new);
        EntityModelLayerRegistry.registerModelLayer(ModModelLayers.PEJELAGARTO, PejelagartoModel::getTexturedModelData);

        EntityRendererFactories.register(ModEntities.PEJELAGARTO_SPIT, PejelagartoSpitEntityRenderer::new);

        DracoPezFinsTintSource.register();
        EntityRendererFactories.register(ModEntities.DRACOPEZ, DracoPezRenderer::new);
        EntityModelLayerRegistry.registerModelLayer(DracoPezModel.DRACOPEZ, DracoPezModel::getTexturedModelData);

        EntityRendererFactories.register(ModEntities.PALGASTER, PalgasterRenderer::new);

        ModKeyBindings.register();
        // Paged mount storage screen (StorageMountTrait), one screen type per page height
        for (var type : ModScreenHandlers.mountStorageTypes()) {
            HandledScreens.register(type, MountStorageScreen::new);
        }
        // TEST ONLY - remove before release
        EntityRendererFactories.register(ModEntities.CLIMBING_TEST, PalgasterRenderer::new);
        EntityRendererFactories.register(ModEntities.FLYING_TEST, PalgasterRenderer::new);
        EntityRendererFactories.register(ModEntities.MOUNT_TEST, PalgasterRenderer::new);
        EntityRendererFactories.register(ModEntities.BUCKING_TEST, PalgasterRenderer::new);
        EntityRendererFactories.register(ModEntities.STORAGE_TEST, PalgasterRenderer::new);
    }
}