package com.jordi.trikivalscreatures.entity.core;

import net.fabricmc.fabric.api.biome.v1.BiomeModifications;
import net.fabricmc.fabric.api.biome.v1.BiomeSelectors;
import net.fabricmc.fabric.api.object.builder.v1.entity.FabricDefaultAttributeRegistry;
import net.minecraft.entity.EntityType;
import net.minecraft.entity.SpawnRestriction;
import net.minecraft.entity.mob.MobEntity;
import net.minecraft.registry.Registries;
import net.minecraft.registry.Registry;
import net.minecraft.registry.RegistryKey;
import net.minecraft.registry.RegistryKeys;
import org.jetbrains.annotations.Nullable;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * The factory: turns a {@link CreatureDefinition} into a registered EntityType with its default
 * attributes, and later adds its natural spawns.
 */
public final class CreatureRegistry {
    private static final Map<EntityType<?>, CreatureDefinition<?>> DEFINITIONS = new HashMap<>();
    private static final List<Entry<?>> ENTRIES = new ArrayList<>();

    private record Entry<E extends MobEntity>(EntityType<E> type, CreatureDefinition<E> definition) {
        void registerSpawn() {
            CreatureDefinition.SpawnRules<E> rules = this.definition.spawnRules();
            if (rules == null) {
                return;
            }
            BiomeModifications.addSpawn(BiomeSelectors.includeByKey(rules.biomes()),
                    this.definition.spawnGroup(), this.type, rules.weight(), rules.minGroup(), rules.maxGroup());
            SpawnRestriction.register(this.type, rules.location(), rules.heightmap(), rules.predicate());
        }
    }

    private CreatureRegistry() {}

    /** Registers the entity type and its default attributes. Call it from a static field in ModEntities. */
    public static <E extends MobEntity> EntityType<E> register(CreatureDefinition<E> definition) {
        RegistryKey<EntityType<?>> key = RegistryKey.of(RegistryKeys.ENTITY_TYPE, definition.id());

        EntityType.Builder<E> builder = EntityType.Builder.create(definition.factory(), definition.spawnGroup())
                .dimensions(definition.width(), definition.height());
        definition.typeConfig().accept(builder);

        EntityType<E> type = Registry.register(Registries.ENTITY_TYPE, definition.id(), builder.build(key));
        DEFINITIONS.put(type, definition);
        ENTRIES.add(new Entry<>(type, definition));

        if (definition.attributes() != null) {
            FabricDefaultAttributeRegistry.register(type, definition.attributes().get());
        }
        return type;
    }

    /** Adds the natural spawns of every registered creature. Call it once from ModEntityGeneration. */
    public static void registerSpawns() {
        for (Entry<?> entry : ENTRIES) {
            entry.registerSpawn();
        }
    }

    /** The definition of one of our creatures, or null for any other entity type. */
    public static @Nullable CreatureDefinition<?> findDefinition(EntityType<?> type) {
        return DEFINITIONS.get(type);
    }

    /** Every registered creature that can spawn naturally (has spawn rules), in registration order. */
    public static List<EntityType<?>> naturalSpawners() {
        List<EntityType<?>> list = new ArrayList<>();
        for (Entry<?> entry : ENTRIES) {
            if (entry.definition().spawnRules() != null) {
                list.add(entry.type());
            }
        }
        return list;
    }

    public static CreatureDefinition<?> definitionOf(EntityType<?> type) {
        CreatureDefinition<?> definition = DEFINITIONS.get(type);
        if (definition == null) {
            throw new IllegalStateException("No CreatureDefinition registered for " + EntityType.getId(type)
                    + ". Register it with CreatureRegistry.register(...).");
        }
        return definition;
    }
}
