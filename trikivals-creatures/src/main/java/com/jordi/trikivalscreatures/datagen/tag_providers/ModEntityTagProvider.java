package com.jordi.trikivalscreatures.datagen.tag_providers;

import com.jordi.trikivalscreatures.entity.ModEntities;
import net.fabricmc.fabric.api.datagen.v1.FabricDataOutput;
import net.fabricmc.fabric.api.datagen.v1.provider.FabricTagProvider;
import net.minecraft.registry.RegistryWrapper;
import net.minecraft.registry.tag.EntityTypeTags;

import java.util.concurrent.CompletableFuture;

public class ModEntityTagProvider extends FabricTagProvider.EntityTypeTagProvider {
    public ModEntityTagProvider(FabricDataOutput output, CompletableFuture<RegistryWrapper.WrapperLookup> registriesFuture) {
        super(output, registriesFuture);
    }

    @Override
    protected void configure(RegistryWrapper.WrapperLookup wrapperLookup) {
        valueLookupBuilder(EntityTypeTags.CAN_BREATHE_UNDER_WATER)
                .add(
                        ModEntities.PEJELAGARTO,
                        ModEntities.DRACOPEZ
                );

        // Can wear the vanilla saddle (vanilla equip logic: right click on horses, dispensers)
        valueLookupBuilder(EntityTypeTags.CAN_EQUIP_SADDLE)
                .add(
                        ModEntities.PALGASTER,
                        // TEST ONLY - remove before release
                        ModEntities.CLIMBING_TEST,
                        ModEntities.FLYING_TEST,
                        ModEntities.MOUNT_TEST,
                        ModEntities.BUCKING_TEST,
                        ModEntities.STORAGE_TEST
                );

        // Floats instead of sinking while ridden in water (vanilla 1.21.11 horse change:
        // LivingEntity.floatIfRidden pushes tagged entities up when the water is above their swim height)
        valueLookupBuilder(EntityTypeTags.CAN_FLOAT_WHILE_RIDDEN)
                .add(
                        ModEntities.PALGASTER,
                        // TEST ONLY - remove before release
                        ModEntities.CLIMBING_TEST,
                        ModEntities.FLYING_TEST,
                        ModEntities.MOUNT_TEST,
                        ModEntities.BUCKING_TEST,
                        ModEntities.STORAGE_TEST
                );
    }
}
