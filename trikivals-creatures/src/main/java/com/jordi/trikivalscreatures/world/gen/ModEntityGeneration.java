package com.jordi.trikivalscreatures.world.gen;

import com.jordi.trikivalscreatures.entity.core.CreatureRegistry;

//Helper class that adds custom mobs to world spawn generation
public class ModEntityGeneration {
    public static void addSpawns() {
        // Spawns of every creature built with the trait framework (biomes, weights and rules are in each definition)
        CreatureRegistry.registerSpawns();
    }
}
