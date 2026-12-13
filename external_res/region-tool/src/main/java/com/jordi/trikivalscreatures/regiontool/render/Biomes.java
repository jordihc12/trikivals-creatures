package com.jordi.trikivalscreatures.regiontool.render;

import java.util.HashMap;
import java.util.Map;

/** Grass, foliage and water tints per biome (vanilla values, rounded). Unknown biomes use plains. */
public final class Biomes {

    /** grass, foliage, water (RGB). */
    public record Tint(int grass, int foliage, int water) {
    }

    private static final Tint PLAINS = new Tint(0x91BD59, 0x77AB2F, 0x3F76E4);
    private static final Map<String, Tint> TABLE = new HashMap<>();

    static {
        t(PLAINS, "plains", "sunflower_plains", "river", "beach", "stony_shore", "stony_peaks", "ocean", "deep_ocean");
        t(new Tint(0x79C05A, 0x59AE30, 0x3F76E4), "forest", "flower_forest");
        t(new Tint(0x88BB67, 0x6BA941, 0x3F76E4), "birch_forest", "old_growth_birch_forest");
        t(new Tint(0x507A32, 0x59AE30, 0x3F76E4), "dark_forest");
        t(new Tint(0x86B783, 0x68A464, 0x287082), "taiga", "old_growth_pine_taiga", "old_growth_spruce_taiga");
        t(new Tint(0x80B497, 0x60A17B, 0x3D57D6), "snowy_taiga", "snowy_plains", "ice_spikes", "snowy_beach", "frozen_river",
                "grove", "snowy_slopes", "jagged_peaks", "frozen_peaks");
        t(new Tint(0x8AB689, 0x6DA36B, 0x3F76E4), "windswept_hills", "windswept_gravelly_hills", "windswept_forest");
        t(new Tint(0xBFB755, 0xAEA42A, 0x3F76E4), "desert", "savanna", "savanna_plateau", "windswept_savanna");
        t(new Tint(0x90814D, 0x9E814D, 0x3F76E4), "badlands", "eroded_badlands", "wooded_badlands");
        t(new Tint(0x59C93C, 0x30BB0B, 0x3F76E4), "jungle", "bamboo_jungle");
        t(new Tint(0x64C73F, 0x3EB80F, 0x3F76E4), "sparse_jungle");
        t(new Tint(0x6A7039, 0x6A7039, 0x617B64), "swamp");
        t(new Tint(0x6A7039, 0x8DB127, 0x3A7A6A), "mangrove_swamp");
        t(new Tint(0x83BB6D, 0x63A948, 0x0E4ECF), "meadow");
        t(new Tint(0xB6DB61, 0xB6DB61, 0x5DB7EF), "cherry_grove");
        t(new Tint(0x55C93F, 0x2BBB0F, 0x3F76E4), "mushroom_fields");
        t(new Tint(0x778272, 0x878D76, 0x76889D), "pale_garden");
        t(new Tint(0x91BD59, 0x77AB2F, 0x43D5EE), "warm_ocean");
        t(new Tint(0x91BD59, 0x77AB2F, 0x45ADF2), "lukewarm_ocean", "deep_lukewarm_ocean");
        t(new Tint(0x91BD59, 0x77AB2F, 0x3D57D6), "cold_ocean", "deep_cold_ocean");
        t(new Tint(0x80B497, 0x60A17B, 0x3938C9), "frozen_ocean", "deep_frozen_ocean");
        t(new Tint(0xBFB755, 0xAEA42A, 0x905957), "nether_wastes", "soul_sand_valley", "crimson_forest", "warped_forest", "basalt_deltas");
    }

    private Biomes() {
    }

    private static void t(Tint tint, String... names) {
        for (String n : names) TABLE.put("minecraft:" + n, tint);
    }

    public static Tint of(String biomeId) {
        if (biomeId == null) return PLAINS;
        Tint t = TABLE.get(biomeId);
        return t == null ? PLAINS : t;
    }
}
