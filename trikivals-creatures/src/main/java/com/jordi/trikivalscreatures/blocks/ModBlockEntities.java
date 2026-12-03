package com.jordi.trikivalscreatures.blocks;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.blocks.egg.CreatureEggBlockEntity;
import net.fabricmc.fabric.api.object.builder.v1.block.entity.FabricBlockEntityTypeBuilder;
import net.minecraft.block.entity.BlockEntityType;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.util.Identifier;

public class ModBlockEntities {

    /** Shared by every creature egg block: add new egg blocks to the list. */
    public static final BlockEntityType<CreatureEggBlockEntity> CREATURE_EGG = Registry.register(
            Registries.BLOCK_ENTITY_TYPE, Identifier.of(TrikiValsCreatures.MOD_ID, "creature_egg"),
            FabricBlockEntityTypeBuilder.create(CreatureEggBlockEntity::new,
                    ModBlocks.PEJELAGARTO_EGG
            ).build());

    public static void registerModBlockEntities() {
        TrikiValsCreatures.LOGGER.info("Registering Mod Block Entities for " + TrikiValsCreatures.MOD_ID);
    }
}
