package com.jordi.trikivalscreatures.test.session;

import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.entity.Entity;
import net.minecraft.entity.EntityType;
import net.minecraft.util.math.BlockPos;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * Remembers where each watched creature <b>first appeared</b> while watching is on. Creatures wander, so "where are
 * they at the end" can't tell whether they spawned inside a tagged area; the first position can. Server thread only.
 */
public final class SpawnWatcher implements ModInitializer {
    public record Sighting(UUID uuid, EntityType<?> type, BlockPos firstPos) {}

    private static Set<EntityType<?>> watched = Set.of();
    private static final Map<UUID, Sighting> SEEN = new LinkedHashMap<>();

    @Override
    public void onInitialize() {
        ServerEntityEvents.ENTITY_LOAD.register((entity, world) -> onLoad(entity));
    }

    private static void onLoad(Entity entity) {
        if (watched.contains(entity.getType()) && !SEEN.containsKey(entity.getUuid())) {
            SEEN.put(entity.getUuid(), new Sighting(entity.getUuid(), entity.getType(), entity.getBlockPos()));
        }
    }

    /** Starts watching these types (forgets earlier sightings). */
    public static void start(Set<EntityType<?>> types) {
        SEEN.clear();
        watched = Set.copyOf(types);
    }

    public static void stop() {
        watched = Set.of();
    }

    public static List<Sighting> sightings() {
        return new ArrayList<>(SEEN.values());
    }
}
