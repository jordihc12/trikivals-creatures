package com.jordi.trikivalscreatures.regiontool.data;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * One creature row of a region or subregion (the Creatures section of the pop-up): one entry of the creature's
 * spawn file in the mod's format ({@code region_spawns/<creature>.json}, claude/region-spawning.md section 3).
 *
 * @param creature creature id, e.g. "trikivals-creatures:pejelagarto"
 * @param weight   0 or more (0 = doesn't spawn there)
 * @param minGroup 0 = the creature's default group size (then maxGroup is 0 too)
 * @param variants empty = the biome rule
 */
public record SpawnRow(String creature, int weight, int minGroup, int maxGroup, List<String> variants) {

    public SpawnRow {
        variants = List.copyOf(variants);
    }

    public boolean hasGroup() {
        return minGroup > 0;
    }

    /** As stored in the tool library (and, with region/subregion added, in a spawn file). */
    public Map<String, Object> toJson() {
        Map<String, Object> m = new LinkedHashMap<>();
        m.put("creature", creature);
        m.put("weight", (long) weight);
        if (hasGroup()) m.put("group", new ArrayList<Object>(List.of((long) minGroup, (long) maxGroup)));
        if (!variants.isEmpty()) m.put("variants", new ArrayList<Object>(variants));
        return m;
    }

    /** Reads a row; null when it's not usable (no creature or weight). */
    public static SpawnRow fromJson(Map<String, Object> m, String creatureOverride) {
        if (m == null) return null;
        String creature = creatureOverride != null ? creatureOverride : Json.str(m.get("creature"));
        if (creature == null || !(m.get("weight") instanceof Number w) || w.intValue() < 0) return null;
        int min = 0, max = 0;
        List<Object> g = Json.arr(m.get("group"));
        if (g != null && g.size() == 2 && g.get(0) instanceof Number a && g.get(1) instanceof Number b
                && a.intValue() >= 1 && b.intValue() >= a.intValue()) {
            min = a.intValue();
            max = b.intValue();
        }
        List<String> variants = new ArrayList<>();
        List<Object> v = Json.arr(m.get("variants"));
        if (v != null) for (Object o : v) if (o instanceof String s && !variants.contains(s)) variants.add(s);
        return new SpawnRow(creature, w.intValue(), min, max, variants);
    }
}
