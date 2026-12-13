package com.jordi.trikivalscreatures.regiontool.data;

import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;

import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * The regions and subregions shown in the left bar. Step 1 (read-only): built from the world
 * (ids found in its chunks, in every dimension, plus the names in its datapack). Groups, colours and
 * regions not used in the world come from the tool library in step 2.
 */
public final class RegionCatalog {

    public enum Kind { REGION, SUBREGION }

    /** One region or subregion. {@code group} null = "Ungrouped". */
    public static final class Entry {
        public final Kind kind;
        public final String id;
        public String name;
        public String group;
        public int chunkCount;
        public boolean visible = true;
        public int colour;

        Entry(Kind kind, String id) {
            this.kind = kind;
            this.id = id;
            this.name = id;
        }
    }

    private final Map<String, Entry> regions = new LinkedHashMap<>();
    private final Map<String, Entry> subregions = new LinkedHashMap<>();

    /**
     * Fixed palettes (step 1: by order; step 4 makes them neighbour-aware). Chosen to stand out on the map:
     * no greens (grass, leaves), sand yellows, water blues or dirt browns. Regions are fills, subregions
     * hatching, so the two palettes don't need to differ from each other.
     */
    public static final int[] REGION_PALETTE = {0xFF2D95, 0xA040FF, 0xFF3B30, 0x00E5FF, 0xFF8A00, 0xFFFFFF,
            0x6A5CFF, 0xFF7AD9, 0xD500F9, 0xB0B0FF, 0xFF5E7E, 0x2A2A2A};
    public static final int[] SUBREGION_PALETTE = {0xFFFFFF, 0xFF00E5, 0x00F0FF, 0xFF4D4D, 0xFF9F1C, 0xB388FF,
            0xFF8FC7, 0x111111, 0xE0E0E0, 0x7C4DFF, 0xFF1744, 0x18FFFF};

    public static RegionCatalog fromWorld(Collection<DimensionIndex> dims, DatapackRegions names) {
        RegionCatalog c = new RegionCatalog();
        Map<String, Integer> regionCounts = new HashMap<>(), subCounts = new HashMap<>();
        for (DimensionIndex d : dims) d.countUsage(regionCounts, subCounts);
        Map<String, Integer> sortedR = new TreeMap<>(regionCounts), sortedS = new TreeMap<>(subCounts);
        names.regionNames.keySet().forEach(id -> sortedR.putIfAbsent(id, 0));
        names.subregionNames.keySet().forEach(id -> sortedS.putIfAbsent(id, 0));
        for (var e : sortedR.entrySet()) {
            Entry en = c.regions.computeIfAbsent(e.getKey(), id -> new Entry(Kind.REGION, id));
            en.chunkCount = e.getValue();
            en.name = names.regionNames.getOrDefault(en.id, en.id);
        }
        for (var e : sortedS.entrySet()) {
            Entry en = c.subregions.computeIfAbsent(e.getKey(), id -> new Entry(Kind.SUBREGION, id));
            en.chunkCount = e.getValue();
            en.name = names.subregionNames.getOrDefault(en.id, en.id);
        }
        int i = 0;
        for (Entry e : c.regions.values()) e.colour = REGION_PALETTE[i++ % REGION_PALETTE.length];
        i = 0;
        for (Entry e : c.subregions.values()) e.colour = SUBREGION_PALETTE[i++ % SUBREGION_PALETTE.length];
        return c;
    }

    public Entry get(Kind kind, String id) {
        return (kind == Kind.REGION ? regions : subregions).get(id);
    }

    public List<Entry> entries(Kind kind) {
        return new ArrayList<>((kind == Kind.REGION ? regions : subregions).values());
    }

    /** Entries of one kind grouped by group name; "Ungrouped" (null key) first, then groups by name. */
    public Map<String, List<Entry>> grouped(Kind kind) {
        Map<String, List<Entry>> out = new LinkedHashMap<>();
        List<Entry> list = entries(kind);
        list.sort(Comparator.comparing((Entry e) -> e.name.toLowerCase()));
        out.put(null, new ArrayList<>());
        TreeMap<String, List<Entry>> named = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Entry e : list) {
            if (e.group == null || e.group.isBlank()) out.get(null).add(e);
            else named.computeIfAbsent(e.group, g -> new ArrayList<>()).add(e);
        }
        out.putAll(named);
        return out;
    }
}
