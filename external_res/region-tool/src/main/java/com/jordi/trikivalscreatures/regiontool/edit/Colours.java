package com.jordi.trikivalscreatures.regiontool.edit;

import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Entry;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Kind;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Function;

/**
 * Automatic colours and patterns (step 4 part 2, decision 15; Jordi 2026-12-14):
 * <ul>
 *     <li>Regions that touch on the map (side by side, any dimension) never share a colour. Sub-regions that touch or
 *     overlap (same chunk) never share a colour; sub-regions in the same chunk never share a pattern.</li>
 *     <li>When a paint stroke makes an entry clash, <b>the entry just painted</b> gets a new colour (and / or pattern),
 *     everywhere it appears; the change is part of the stroke's undo step.</li>
 *     <li>The new colour: one no neighbour uses (else the one used by the fewest neighbours), with the best contrast
 *     against the average terrain colour under the entry's chunks, then the least used one.</li>
 *     <li>Colours are otherwise stable: nothing changes unless a clash forces it.</li>
 * </ul>
 */
public final class Colours {

    /** One colour / pattern change of an entry (undoable). */
    public record Change(Kind kind, String id, int oldColour, int newColour, int oldPattern, int newPattern) {
    }

    /** Average terrain colour (0xRRGGBB) under an entry's chunks, or null when not known. */
    public interface Terrain extends Function<Entry, Integer> {
    }

    private Colours() {
    }

    /** Ids of the same kind that touch or (sub-regions) overlap each id, over every dimension. */
    public static Map<String, Set<String>> neighbours(WorldModel m, Kind kind) {
        Map<String, Set<String>> out = new HashMap<>();
        for (String dim : m.indexes.keySet()) {
            for (long key : m.tagged(dim)) {
                Set<String> here = ids(m.tags(dim, key), kind);
                if (here.isEmpty()) continue;
                if (kind == Kind.SUBREGION) for (String a : here) for (String b : here) if (!a.equals(b)) link(out, a, b);
                int x = DimensionIndex.keyX(key), z = DimensionIndex.keyZ(key);
                long[] around = {DimensionIndex.key(x + 1, z), DimensionIndex.key(x, z + 1)};
                for (long n : around) {
                    for (String b : ids(m.tags(dim, n), kind)) for (String a : here) if (!a.equals(b)) link(out, a, b);
                }
            }
        }
        return out;
    }

    /** Sub-regions that share a chunk with each sub-region (for patterns). */
    public static Map<String, Set<String>> overlaps(WorldModel m) {
        Map<String, Set<String>> out = new HashMap<>();
        for (String dim : m.indexes.keySet()) {
            for (long key : m.tagged(dim)) {
                List<String> subs = m.tags(dim, key).subregions();
                for (String a : subs) for (String b : subs) if (!a.equals(b)) link(out, a, b);
            }
        }
        return out;
    }

    /**
     * After a stroke with {@code painted}: gives it a new colour / pattern if it now clashes with a neighbour.
     * Applies the change and returns it (empty when nothing changed).
     */
    public static List<Change> fixAfterPaint(WorldModel m, Entry painted, Terrain terrain) {
        List<Change> out = new ArrayList<>();
        if (painted == null || m.catalog.get(painted.kind, painted.id) != painted) return out;
        Change c = fix(m, painted, neighbours(m, painted.kind), painted.kind == Kind.SUBREGION ? overlaps(m) : Map.of(), terrain);
        if (c != null) out.add(c);
        if (painted.kind == Kind.REGION) {
            // a region painted under sub-regions: those sub-regions must still stand out on it
            Set<String> subs = new java.util.TreeSet<>();
            for (String dim : m.indexes.keySet()) {
                for (long key : m.tagged(dim)) {
                    ChunkTags t = m.tags(dim, key);
                    if (painted.id.equals(t.region())) subs.addAll(t.subregions());
                }
            }
            if (!subs.isEmpty()) {
                Map<String, Set<String>> nb = neighbours(m, Kind.SUBREGION), ov = overlaps(m);
                for (String id : subs) {
                    Entry sub = m.catalog.get(Kind.SUBREGION, id);
                    Change sc = sub == null ? null : fix(m, sub, nb, ov, terrain);
                    if (sc != null) out.add(sc);
                }
            }
        }
        return out;
    }

    /**
     * When a world opens: fixes every clash already there (ids in order, so it's always the same result). Not undoable.
     */
    public static List<Change> fixAll(WorldModel m, Terrain terrain) {
        List<Change> out = new ArrayList<>();
        for (Kind k : Kind.values()) {
            Map<String, Set<String>> nb = neighbours(m, k);
            Map<String, Set<String>> ov = k == Kind.SUBREGION ? overlaps(m) : Map.of();
            List<Entry> list = m.catalog.entries(k);
            list.sort((a, b) -> a.id.compareTo(b.id));
            for (Entry e : list) {
                Change c = fix(m, e, nb, ov, terrain);
                if (c != null) out.add(c);
            }
        }
        return out;
    }

    private static Change fix(WorldModel m, Entry e, Map<String, Set<String>> nb, Map<String, Set<String>> ov, Terrain terrain) {
        RegionCatalog cat = m.catalog;
        Map<Integer, Integer> neighbourColours = new HashMap<>();
        for (String id : nb.getOrDefault(e.id, Set.of())) {
            Entry o = cat.get(e.kind, id);
            if (o != null) neighbourColours.merge(o.colour, 1, Integer::sum);
        }
        int colour = e.colour, pattern = e.pattern;
        // a sub-region's hatching must stand out from the regions it sits on (Nido's deep pink vanished on Mallorca)
        Set<Integer> under = e.kind == Kind.SUBREGION ? regionColoursUnder(m, e.id) : Set.of();
        boolean tooClose = false;
        for (int u : under) if (distance(u, e.colour) < MIN_CONTRAST) tooClose = true;
        if (neighbourColours.containsKey(e.colour) || tooClose) {
            colour = pickColour(cat, e, neighbourColours, under, terrain == null ? null : terrain.apply(e));
        }
        if (e.kind == Kind.SUBREGION) {
            Set<Integer> used = new HashSet<>();
            for (String id : ov.getOrDefault(e.id, Set.of())) {
                Entry o = cat.get(e.kind, id);
                if (o != null) used.add(o.pattern);
            }
            if (used.contains(e.pattern)) {
                for (int p = 0; p < RegionCatalog.PATTERNS; p++) {
                    if (!used.contains(p)) {
                        pattern = p;
                        break;
                    }
                }
            }
        }
        if (colour == e.colour && pattern == e.pattern) return null;
        Change c = new Change(e.kind, e.id, e.colour, colour, e.pattern, pattern);
        apply(cat, c, true);
        return c;
    }

    /** The best colour for {@code e}: free among its neighbours, then terrain contrast, then least used overall. */
    /** Sub-region colours closer than this (RGB distance) to a region under them are changed. */
    static final double MIN_CONTRAST = 120;

    /** The colours of the regions on the chunks of a sub-region (every dimension). */
    static Set<Integer> regionColoursUnder(WorldModel m, String sub) {
        Set<Integer> out = new HashSet<>();
        for (String dim : m.indexes.keySet()) {
            for (long key : m.tagged(dim)) {
                ChunkTags t = m.tags(dim, key);
                if (t.region() == null || !t.subregions().contains(sub)) continue;
                Entry r = m.catalog.get(Kind.REGION, t.region());
                if (r != null) out.add(r.colour);
            }
        }
        return out;
    }

    static int pickColour(RegionCatalog cat, Entry e, Map<Integer, Integer> neighbourColours, Set<Integer> under, Integer terrainRgb) {
        int[] palette = RegionCatalog.palette(e.kind);
        Map<Integer, Integer> uses = new HashMap<>();
        for (Entry o : cat.entries(e.kind)) if (o != e) uses.merge(o.colour, 1, Integer::sum);
        int best = palette[0];
        double bestScore = Double.NEGATIVE_INFINITY;
        for (int c : palette) {
            if (c == e.colour) continue;
            double score = -1000.0 * neighbourColours.getOrDefault(c, 0);
            for (int u : under) if (distance(u, c) < MIN_CONTRAST) score -= 500;
            if (terrainRgb != null) score += distance(c, terrainRgb) / 4.0; // up to ~110
            score -= 3.0 * uses.getOrDefault(c, 0);
            if (score > bestScore) {
                bestScore = score;
                best = c;
            }
        }
        return best;
    }

    /** Sets the colour / pattern of a change ({@code forward}) or puts the old one back. */
    public static void apply(RegionCatalog cat, Change c, boolean forward) {
        Entry e = cat.get(c.kind(), c.id());
        if (e == null) return;
        e.colour = forward ? c.newColour() : c.oldColour();
        e.pattern = forward ? c.newPattern() : c.oldPattern();
    }

    /** Euclidean RGB distance (0..441). */
    static double distance(int a, int b) {
        int dr = ((a >> 16) & 0xFF) - ((b >> 16) & 0xFF), dg = ((a >> 8) & 0xFF) - ((b >> 8) & 0xFF), db = (a & 0xFF) - (b & 0xFF);
        return Math.sqrt(dr * dr + dg * dg + db * db);
    }

    private static Set<String> ids(ChunkTags t, Kind kind) {
        Set<String> s = new LinkedHashSet<>();
        if (kind == Kind.REGION) {
            if (t.region() != null) s.add(t.region());
        } else {
            s.addAll(t.subregions());
        }
        return s;
    }

    private static void link(Map<String, Set<String>> m, String a, String b) {
        m.computeIfAbsent(a, x -> new HashSet<>()).add(b);
        m.computeIfAbsent(b, x -> new HashSet<>()).add(a);
    }
}
