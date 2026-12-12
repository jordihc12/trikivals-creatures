package com.jordi.trikivalscreatures.world.gen;

import com.jordi.trikivalscreatures.entity.core.CreatureRegistry;

//Helper class that adds custom mobs to world spawn generation
public class ModEntityGeneration {
    public static void addSpawns() {
        // Spawn rules of every creature built with the trait framework (block-level rules from each definition).
        // Where they spawn comes from region data on chunks: see world/region/RegionSpawns
        CreatureRegistry.registerSpawns();
    }
}
