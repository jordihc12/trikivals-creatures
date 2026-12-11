package com.jordi.trikivalscreatures.entity;

import com.jordi.trikivalscreatures.TrikiValsCreatures;
import com.jordi.trikivalscreatures.entity.core.CreatureRegistry;
import com.jordi.trikivalscreatures.entity.debug.BuckingTestEntity;
import com.jordi.trikivalscreatures.entity.debug.ClimbingTestEntity;
import com.jordi.trikivalscreatures.entity.debug.FlyingTestEntity;
import com.jordi.trikivalscreatures.entity.debug.MountTestEntity;
import com.jordi.trikivalscreatures.entity.debug.StorageTestEntity;
import com.jordi.trikivalscreatures.entity.dracopez.DracoPezEntity;
import com.jordi.trikivalscreatures.entity.palgaster.PalgasterEntity;
import com.jordi.trikivalscreatures.entity.pejelagarto.PejelagartoEntity;
import com.jordi.trikivalscreatures.entity.pejelagarto.spit.PejelagartoSpitEntity;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnGroup;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import net.minecraft.util.Identifier;

//Helper class that initialize custom Mobs
public class ModEntities {
    private static final RegistryKey<EntityType<?>> PEJELAGARTO_SPIT_KEY =
            RegistryKey.of(RegistryKeys.ENTITY_TYPE, Identifier.of(TrikiValsCreatures.MOD_ID, "pejelagarto_spit"));

    // Creatures built with the trait framework: one line each (type, attributes and spawns come from the definition)
    public static final EntityType<PejelagartoEntity> PEJELAGARTO = CreatureRegistry.register(PejelagartoEntity.DEFINITION);
    public static final EntityType<DracoPezEntity> DRACOPEZ = CreatureRegistry.register(DracoPezEntity.DEFINITION);

    public static final EntityType<PejelagartoSpitEntity> PEJELAGARTO_SPIT = Registry.register(Registries.ENTITY_TYPE,
            Identifier.of(TrikiValsCreatures.MOD_ID, "pejelagarto_spit"),
            EntityType.Builder.create((EntityType.EntityFactory<PejelagartoSpitEntity>)PejelagartoSpitEntity::new, SpawnGroup.MISC)
                    .dimensions(0.25F, 0.25F).build(PEJELAGARTO_SPIT_KEY));

    public static final EntityType<PalgasterEntity> PALGASTER = CreatureRegistry.register(PalgasterEntity.DEFINITION);

    // TEST ONLY - remove before release: Palgaster that climbs walls (ClimberTrait as a mount)
    public static final EntityType<ClimbingTestEntity> CLIMBING_TEST = CreatureRegistry.register(ClimbingTestEntity.DEFINITION);
    // TEST ONLY - remove before release: white Palgaster that flies and climbs (FlyingTrait as a mount)
    public static final EntityType<FlyingTestEntity> FLYING_TEST = CreatureRegistry.register(FlyingTestEntity.DEFINITION);
    // TEST ONLY - remove before release: palomino Palgaster on a normal base (MountTrait)
    public static final EntityType<MountTestEntity> MOUNT_TEST = CreatureRegistry.register(MountTestEntity.DEFINITION);
    // TEST ONLY - remove before release: castaño Palgaster, tameable, spawns untamed (BuckingTrait)
    public static final EntityType<BuckingTestEntity> BUCKING_TEST = CreatureRegistry.register(BuckingTestEntity.DEFINITION);
    // TEST ONLY - remove before release: tordo Palgaster with paged storage (StorageMountTrait)
    public static final EntityType<StorageTestEntity> STORAGE_TEST = CreatureRegistry.register(StorageTestEntity.DEFINITION);

    public static void registerEntities() {
        TrikiValsCreatures.LOGGER.info("Registering entities!");
    }
}
