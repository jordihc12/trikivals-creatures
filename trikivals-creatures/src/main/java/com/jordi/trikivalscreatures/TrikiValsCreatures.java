package com.jordi.trikivalscreatures;

import com.jordi.trikivalscreatures.blocks.ModBlockEntities;
import com.jordi.trikivalscreatures.effect.ModEffects;
import com.jordi.trikivalscreatures.network.RiderKeyPayload;
import com.jordi.trikivalscreatures.screen.ModScreenHandlers;
import com.jordi.trikivalscreatures.blocks.ModBlocks;
import com.jordi.trikivalscreatures.entity.ModEntities;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoEntity;
import com.jordi.trikivalscreatures.items.ModItemGroups;
import com.jordi.trikivalscreatures.items.ModItems;
import com.jordi.trikivalscreatures.sound.ModSounds;
import com.jordi.trikivalscreatures.world.gen.ModEntityGeneration;
import com.jordi.trikivalscreatures.world.region.RegionSpawning;
import net.fabricmc.api.ModInitializer;

import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class TrikiValsCreatures implements ModInitializer {
	public static final String MOD_ID = "trikivals-creatures";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {

		LOGGER.info("Hello Fabric world!");
        ModEffects.registerEffects();
        RiderKeyPayload.register();
        ModEntities.registerEntities();

        ModItemGroups.registerItemGroups();

        ModBlocks.registerModBlocks();
        ModBlockEntities.registerModBlockEntities();
        ModItems.registerModItems();
        ModScreenHandlers.registerScreenHandlers();
        ModEntityGeneration.addSpawns();
        RegionSpawning.register();
        ModSounds.registerSounds();
	}

    public static void LogStringInfo(Object object, String text) {
        LOGGER.info("[{}] {}", object.getClass().getName(), text);
    }

    public static void LogStringError(Object object, String text) {
        LOGGER.error("[{}] {}", object.getClass().getName(), text);
    }

    public static void LogStringWarning(Object object, String text) {
        LOGGER.warn("[{}] {}", object.getClass().getName(), text);
    }
}