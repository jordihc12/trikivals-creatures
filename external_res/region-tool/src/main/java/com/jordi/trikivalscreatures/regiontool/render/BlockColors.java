package com.jordi.trikivalscreatures.regiontool.render;

import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Map colour of a block (seen from above). A fixed table for common blocks, then name rules
 * (wool, concrete, leaves, logs...), then grey. Grass, foliage and water are tinted by biome
 * ({@link Biomes}); their entries carry a tint kind instead of a final colour.
 */
public final class BlockColors {

    public static final int TINT_NONE = 0, TINT_GRASS = 1, TINT_FOLIAGE = 2, TINT_WATER = 3;

    /** Colour (RGB) and how it's tinted. Flags: air (skipped), water (see-through), transparent plant. */
    public record Info(int rgb, int tint, boolean air, boolean water) {
    }

    private static final Info AIR = new Info(0, TINT_NONE, true, false);
    private static final Map<String, Info> TABLE = new HashMap<>();
    private static final Map<String, Info> CACHE = new ConcurrentHashMap<>();

    private static final String[] DYES = {"white", "light_gray", "gray", "black", "brown", "red", "orange", "yellow",
            "lime", "green", "cyan", "light_blue", "blue", "purple", "magenta", "pink"};
    private static final int[] DYE_RGB = {0xE9ECEC, 0x8E8E86, 0x3E4447, 0x15151A, 0x724728, 0xA12722, 0xF07613, 0xF8C527,
            0x70B919, 0x546D1B, 0x158991, 0x3AAFD9, 0x35399D, 0x792AAC, 0xBD44B3, 0xED8DAC};

    static {
        for (String a : new String[]{"air", "cave_air", "void_air", "light", "barrier", "structure_void"}) TABLE.put(a, AIR);
        tint("grass_block", 0x7F7F7F, TINT_GRASS);
        tint("short_grass", 0x7F7F7F, TINT_GRASS);
        tint("tall_grass", 0x7F7F7F, TINT_GRASS);
        tint("fern", 0x7F7F7F, TINT_GRASS);
        tint("large_fern", 0x7F7F7F, TINT_GRASS);
        tint("vine", 0x6A6A6A, TINT_FOLIAGE);
        tint("sugar_cane", 0x9A9A9A, TINT_GRASS);
        TABLE.put("water", new Info(0x8A8A8A, TINT_WATER, false, true));
        TABLE.put("bubble_column", new Info(0x8A8A8A, TINT_WATER, false, true));
        for (String w : new String[]{"seagrass", "tall_seagrass", "kelp", "kelp_plant"}) TABLE.put(w, new Info(0x8A8A8A, TINT_WATER, false, true));
        put("stone", 0x7D7D7D); put("cobblestone", 0x7A7A7A); put("mossy_cobblestone", 0x6E7A5E);
        put("granite", 0x956755); put("diorite", 0xBCBCBC); put("andesite", 0x888889); put("tuff", 0x6C6D66);
        put("calcite", 0xDFE0DC); put("deepslate", 0x505053); put("cobbled_deepslate", 0x4D4D50); put("bedrock", 0x555555);
        put("dirt", 0x866043); put("coarse_dirt", 0x77553B); put("rooted_dirt", 0x90684D); put("podzol", 0x5B3F18);
        put("mycelium", 0x6F6265); put("dirt_path", 0x947A41); put("farmland", 0x5A3A1F); put("mud", 0x3C3A3D);
        put("clay", 0xA0A6B3); put("gravel", 0x837F7E); put("sand", 0xDBCFA3); put("red_sand", 0xBE6621);
        put("sandstone", 0xD8CB9B); put("red_sandstone", 0xBA6421); put("suspicious_sand", 0xD5C89B);
        put("snow", 0xF3FAFA); put("snow_block", 0xF3FAFA); put("powder_snow", 0xF3FAFA); put("ice", 0x91B7FD);
        put("packed_ice", 0x8DB4FA); put("blue_ice", 0x74A8FD); put("frosted_ice", 0x8CB4FA);
        put("moss_block", 0x596E2D); put("moss_carpet", 0x596E2D); put("pale_moss_block", 0x6B7069);
        put("lava", 0xCF5B13); put("magma_block", 0x8E3F1F); put("obsidian", 0x0F0A18); put("crying_obsidian", 0x200A3C);
        put("netherrack", 0x6F3534); put("nether_bricks", 0x2C1519); put("soul_sand", 0x513E32); put("soul_soil", 0x4B3A2E);
        put("crimson_nylium", 0x852323); put("warped_nylium", 0x2B7265); put("basalt", 0x515155); put("blackstone", 0x2A2429);
        put("glowstone", 0xAB8654); put("nether_wart_block", 0x730303); put("warped_wart_block", 0x167E86);
        put("shroomlight", 0xF09347); put("nether_quartz_ore", 0x75413E); put("nether_gold_ore", 0x73372A);
        put("ancient_debris", 0x5F4039); put("bone_block", 0xD1CEB5); put("crimson_roots", 0x7E0A1B); put("warped_roots", 0x14969B);
        put("end_stone", 0xDBDE9E); put("purpur_block", 0xA97DA9); put("chorus_plant", 0x5D395D); put("chorus_flower", 0x977597);
        put("terracotta", 0x985E43); put("prismarine", 0x63A097); put("sea_lantern", 0xACC7BE); put("sponge", 0xC3C04A);
        put("pumpkin", 0xC67614); put("melon", 0x6F9224); put("hay_block", 0xA68B0C); put("cactus", 0x547F2A);
        put("bamboo", 0x5D8E1E); put("lily_pad", 0x208030); put("dead_bush", 0x6B4F29); put("brown_mushroom_block", 0x957051);
        put("red_mushroom_block", 0xC82E2D); put("mushroom_stem", 0xCBC5BA); put("glass", 0xBFDCE0); put("bricks", 0x976253);
        put("stone_bricks", 0x7A797A); put("mossy_stone_bricks", 0x737969); put("oak_planks", 0xA2834F); put("spruce_planks", 0x735531);
        put("birch_planks", 0xC0AF79); put("jungle_planks", 0xA07351); put("acacia_planks", 0xA85A32); put("dark_oak_planks", 0x432B14);
        put("mangrove_planks", 0x763631); put("cherry_planks", 0xE3B3AD); put("crimson_planks", 0x653047); put("warped_planks", 0x2B6963);
        put("bamboo_planks", 0xC2AD51); put("pale_oak_planks", 0xE4D9D6); put("oak_log", 0x6D5532); put("spruce_log", 0x3A2716);
        put("birch_log", 0xD7D3C9); put("jungle_log", 0x55441A); put("acacia_log", 0x676157); put("dark_oak_log", 0x3C2E1A);
        put("mangrove_log", 0x544328); put("cherry_log", 0x371F24); put("pale_oak_log", 0x4B4441); put("mangrove_roots", 0x4B3C27);
        put("crimson_stem", 0x5C1A1E); put("warped_stem", 0x3A3A4D); put("azalea_leaves", 0x5A7525); put("flowering_azalea_leaves", 0x646B3B);
        put("cherry_leaves", 0xE5ADC2); put("pale_oak_leaves", 0xA0A69C); put("spruce_leaves", 0x3E5F3E); put("birch_leaves", 0x6D8D4C);
        put("mangrove_leaves", 0x4E8A25); put("coal_ore", 0x6A6A6A); put("iron_ore", 0x88807B); put("copper_ore", 0x7C7D72);
        put("gold_ore", 0x8F8C7D); put("redstone_ore", 0x8C6E6E); put("emerald_ore", 0x6D8074); put("lapis_ore", 0x637090);
        put("diamond_ore", 0x79908F); put("amethyst_block", 0x8663BE); put("budding_amethyst", 0x84609D); put("dripstone_block", 0x866B5C);
        put("pointed_dripstone", 0x816657); put("sculk", 0x0D1E24); put("sculk_vein", 0x0D2A2E); put("torch", 0xE9C566);
        put("rail", 0x7D6E58); put("sweet_berry_bush", 0x3F6F3B); put("big_dripleaf", 0x6F9033); put("small_dripleaf", 0x6F9033);
        put("glow_lichen", 0x70837A); put("hanging_roots", 0x9D6F5A); put("spore_blossom", 0xCF6195); put("cave_vines", 0x5A6D29);
        put("cave_vines_plant", 0x5A6D29); put("azalea", 0x667D30); put("flowering_azalea", 0x737B4C); put("pink_petals", 0xF0A2C9);
        put("wildflowers", 0xC9B36A); put("leaf_litter", 0x8E6E3E); put("bush", 0x5C8A2E); put("firefly_bush", 0x5D6A33);
        put("cactus_flower", 0xD3779E); put("short_dry_grass", 0xBBA266); put("tall_dry_grass", 0xBBA266);
        put("resin_clump", 0xD9661C); put("creaking_heart", 0x4B4441); put("pale_hanging_moss", 0x6B7069);
    }

    private BlockColors() {
    }

    private static void put(String name, int rgb) {
        TABLE.put(name, new Info(rgb, TINT_NONE, false, false));
    }

    private static void tint(String name, int rgb, int tint) {
        TABLE.put(name, new Info(rgb, tint, false, false));
    }

    /** Colour info for a namespaced block id ("minecraft:stone"). Other namespaces use the same rules on their path. */
    public static Info of(String id) {
        return CACHE.computeIfAbsent(id, BlockColors::lookup);
    }

    private static Info lookup(String id) {
        String n = id.contains(":") ? id.substring(id.indexOf(':') + 1) : id;
        Info t = TABLE.get(n);
        if (t != null) return t;
        if (n.endsWith("_leaves")) return new Info(0x6A6A6A, TINT_FOLIAGE, false, false);
        for (int i = 0; i < DYES.length; i++) {
            if (n.startsWith(DYES[i] + "_")) {
                int base = DYE_RGB[i];
                if (n.contains("terracotta")) return info(mix(base, 0x985E43, 0.55));
                if (n.contains("glass")) return info(mix(base, 0xFFFFFF, 0.3));
                return info(base);
            }
        }
        if (n.startsWith("potted_") || n.endsWith("_button") || n.endsWith("_pressure_plate") || n.endsWith("_sign")
                || n.endsWith("_torch") || n.endsWith("_carpet") && !n.startsWith("moss")) {
            return lookupSubstitute(n);
        }
        if (n.endsWith("_tulip") || n.equals("poppy") || n.equals("rose_bush")) return info(0xB43A2D);
        if (n.equals("dandelion") || n.equals("sunflower")) return info(0xE2C22C);
        if (n.contains("orchid") || n.contains("allium") || n.contains("lilac") || n.contains("peony")) return info(0xB879C9);
        if (n.contains("oxeye") || n.contains("azure") || n.contains("lily_of")) return info(0xD6DCD6);
        if (n.contains("cornflower")) return info(0x4669C7);
        if (n.contains("coral")) return info(0xC25A84);
        if (n.contains("copper")) return info(n.contains("oxidized") ? 0x52A383 : n.contains("weathered") ? 0x6C9A70 : n.contains("exposed") ? 0xA27D67 : 0xC06A4F);
        String[] woods = {"oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "crimson", "warped", "bamboo", "pale_oak"};
        for (String w : woods) {
            if (n.startsWith(w + "_") || n.startsWith("stripped_" + w)) {
                if (n.endsWith("_log") || n.endsWith("_wood") || n.endsWith("_stem") || n.endsWith("_hyphae")) {
                    Info log = TABLE.get(w + (w.equals("crimson") || w.equals("warped") ? "_stem" : "_log"));
                    if (log != null && !n.startsWith("stripped_")) return log;
                }
                Info planks = TABLE.get(w + "_planks");
                if (planks != null) return planks;
            }
        }
        if (n.contains("deepslate")) return TABLE.get("deepslate");
        if (n.contains("blackstone")) return TABLE.get("blackstone");
        if (n.contains("sandstone")) return TABLE.get(n.contains("red") ? "red_sandstone" : "sandstone");
        if (n.contains("nether_brick")) return TABLE.get("nether_bricks");
        if (n.contains("prismarine")) return TABLE.get("prismarine");
        if (n.contains("purpur")) return TABLE.get("purpur_block");
        if (n.contains("end_stone")) return TABLE.get("end_stone");
        if (n.contains("brick")) return TABLE.get("bricks");
        if (n.contains("quartz")) return info(0xEBE5DE);
        if (n.contains("tuff")) return TABLE.get("tuff");
        if (n.contains("andesite")) return TABLE.get("andesite");
        if (n.contains("diorite")) return TABLE.get("diorite");
        if (n.contains("granite")) return TABLE.get("granite");
        if (n.contains("stone")) return TABLE.get("stone");
        if (n.endsWith("_ore")) return TABLE.get("stone");
        if (n.contains("ice")) return TABLE.get("ice");
        if (n.contains("snow")) return TABLE.get("snow");
        if (n.contains("mushroom")) return info(0x9A7A61);
        return info(0x8F8F8F);
    }

    private static Info lookupSubstitute(String n) {
        String base = n.replace("potted_", "").replace("_button", "_planks").replace("_pressure_plate", "_planks")
                .replace("_wall_sign", "_planks").replace("_hanging_sign", "_planks").replace("_sign", "_planks")
                .replace("_carpet", "_wool");
        if (base.equals(n)) return info(0x8F8F8F);
        return lookup(base);
    }

    private static Info info(int rgb) {
        return new Info(rgb, TINT_NONE, false, false);
    }

    /** Mixes two RGB colours: t = 0 gives a, t = 1 gives b. */
    public static int mix(int a, int b, double t) {
        int r = (int) Math.round(((a >> 16) & 255) * (1 - t) + ((b >> 16) & 255) * t);
        int g = (int) Math.round(((a >> 8) & 255) * (1 - t) + ((b >> 8) & 255) * t);
        int bl = (int) Math.round((a & 255) * (1 - t) + (b & 255) * t);
        return (r << 16) | (g << 8) | bl;
    }

    /** Multiplies an RGB colour by a tint (both 0..255 per channel). */
    public static int multiply(int base, int tint) {
        int r = ((base >> 16) & 255) * ((tint >> 16) & 255) / 255;
        int g = ((base >> 8) & 255) * ((tint >> 8) & 255) / 255;
        int b = (base & 255) * (tint & 255) / 255;
        return (r << 16) | (g << 8) | b;
    }

    /** Brightness change: factor 1 = same, > 1 lighter, < 1 darker. */
    public static int shade(int rgb, double f) {
        int r = Math.min(255, (int) (((rgb >> 16) & 255) * f));
        int g = Math.min(255, (int) (((rgb >> 8) & 255) * f));
        int b = Math.min(255, (int) ((rgb & 255) * f));
        return (r << 16) | (g << 8) | b;
    }
}
