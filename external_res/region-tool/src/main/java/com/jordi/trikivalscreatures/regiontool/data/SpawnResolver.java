package com.jordi.trikivalscreatures.regiontool.data;

import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Entry;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Kind;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/**
 * Which of our creatures spawn in a chunk, from the creature rows in the lists (unsaved edits included). Same rule as
 * the mod ({@code RegionSpawns.matchingEntry}, claude/region-spawning.md rule 5): the highest-weight subregion entry
 * of the chunk wins (strictly higher, so on a tie the first entry in the spawn file wins); only when no subregion of
 * the chunk has an entry does the region's entry count. The tool writes the spawn files with regions first, then
 * subregions, each sorted by id ({@code DatapackWriter}), so a tie goes to the subregion with the smallest id.
 * Only the region data is used: the game's block rules (sand, water depth, light) are not checked here.
 */
public final class SpawnResolver {

    /** One entry that matches the chunk: the region or subregion and its row for the creature. */
    public record Match(Entry entry, SpawnRow row) {
    }

    /**
     * What a creature gets in a chunk.
     *
     * @param creature     the creature id
     * @param info         the creature from the mod's file, or null when the file doesn't list it
     * @param weight       resolved weight (0 = doesn't spawn here)
     * @param minGroup     group size, filled in from the creature's default when the row has none
     * @param defaultGroup true when the group is the creature's default
     * @param variants     the entry's variants; empty = the biome rule
     * @param winner       the entry that counts
     * @param others       the other matching entries, which lose (subregions first, then the region)
     */
    public record Result(String creature, CreatureCatalog.Creature info, int weight, int minGroup, int maxGroup,
                         boolean defaultGroup, List<String> variants, Match winner, List<Match> others) {

        public boolean spawns() {
            return weight > 0;
        }

        /** Water creatures ("water_ambient", "water_creature", "underground_water_creature", "axolotls") vs the rest. */
        public boolean water() {
            String g = info == null ? null : info.spawnGroup();
            return g != null && (g.contains("water") || g.equals("axolotls"));
        }
    }

    private SpawnResolver() {
    }

    /** Every creature with a matching entry in a chunk, in the creature file's order (then unknown ids, sorted). */
    public static List<Result> resolve(RegionCatalog catalog, CreatureCatalog creatures, ChunkTags tags) {
        List<Result> out = new ArrayList<>();
        if (catalog == null || tags == null || tags.isEmpty()) return out;
        Set<String> ids = new LinkedHashSet<>();
        if (creatures != null) for (CreatureCatalog.Creature c : creatures.creatures) ids.add(c.id());
        List<String> unknown = new ArrayList<>();
        for (Entry e : entries(catalog, tags)) {
            for (SpawnRow r : e.spawns) if (!ids.contains(r.creature()) && !unknown.contains(r.creature())) unknown.add(r.creature());
        }
        unknown.sort(Comparator.naturalOrder());
        ids.addAll(unknown);
        for (String id : ids) {
            Result r = resolve(catalog, creatures, tags, id);
            if (r != null) out.add(r);
        }
        return out;
    }

    /** One creature in a chunk, or null when no entry of the chunk has a row for it. */
    public static Result resolve(RegionCatalog catalog, CreatureCatalog creatures, ChunkTags tags, String creature) {
        if (catalog == null || tags == null || tags.isEmpty()) return null;
        List<Match> subs = new ArrayList<>();
        for (String id : sortedSubregions(tags)) {
            Entry e = catalog.get(Kind.SUBREGION, id);
            SpawnRow row = e == null ? null : row(e, creature);
            if (row != null) subs.add(new Match(e, row));
        }
        Match region = null;
        Entry re = catalog.get(Kind.REGION, tags.region());
        if (re != null) {
            SpawnRow row = row(re, creature);
            if (row != null) region = new Match(re, row);
        }
        Match best = null;
        for (Match m : subs) if (best == null || m.row().weight() > best.row().weight()) best = m;
        if (best == null) best = region;
        if (best == null) return null;
        List<Match> others = new ArrayList<>();
        for (Match m : subs) if (m != best) others.add(m);
        if (region != null && region != best) others.add(region);
        CreatureCatalog.Creature info = creatures == null ? null : creatures.byId(creature);
        SpawnRow w = best.row();
        boolean def = !w.hasGroup();
        int min = def ? (info == null ? 1 : info.defaultMin()) : w.minGroup();
        int max = def ? (info == null ? 1 : info.defaultMax()) : w.maxGroup();
        return new Result(creature, info, w.weight(), min, max, def, w.variants(), best, List.copyOf(others));
    }

    /** The regions and subregions of a chunk that are in the lists. */
    private static List<Entry> entries(RegionCatalog catalog, ChunkTags tags) {
        List<Entry> out = new ArrayList<>();
        Entry r = catalog.get(Kind.REGION, tags.region());
        if (r != null) out.add(r);
        for (String s : tags.subregions()) {
            Entry e = catalog.get(Kind.SUBREGION, s);
            if (e != null) out.add(e);
        }
        return out;
    }

    /** The chunk's subregions in spawn-file order (by id), so ties resolve like in the game. */
    private static List<String> sortedSubregions(ChunkTags tags) {
        List<String> s = new ArrayList<>(tags.subregions());
        s.sort(Comparator.naturalOrder());
        return s;
    }

    private static SpawnRow row(Entry e, String creature) {
        for (SpawnRow r : e.spawns) if (r.creature().equals(creature)) return r;
        return null;
    }
}
