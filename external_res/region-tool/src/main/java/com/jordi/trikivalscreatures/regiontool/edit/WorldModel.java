package com.jordi.trikivalscreatures.regiontool.edit;

import com.jordi.trikivalscreatures.regiontool.data.CreatureCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Entry;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Kind;
import com.jordi.trikivalscreatures.regiontool.world.ChunkTags;
import com.jordi.trikivalscreatures.regiontool.world.DimensionIndex;
import com.jordi.trikivalscreatures.regiontool.world.WorldSave;

import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * The opened world plus the changes made in the tool (design: step 2). The base is the world's region map (the
 * {@code region_map} files of its datapacks, see {@link com.jordi.trikivalscreatures.regiontool.data.DatapackMap};
 * since 2026-12-18 the chunks themselves are never changed); changes are kept here in memory per dimension until
 * they are saved into {@code tvc-regions.zip}. Also owns the region catalog and the undo history, and recounts chunks
 * per region after each change.
 */
public final class WorldModel {

    public static final String FULL = "minecraft:full";

    public final WorldSave save;
    public final Map<String, DimensionIndex> indexes;
    /** The region map as last read or saved: dimension id -> chunk key -> tags (only chunks with tags). */
    private final Map<String, Map<Long, ChunkTags>> base;
    public final RegionCatalog catalog;
    public final CreatureCatalog creatures;
    public final History history = new History();
    /** Goes up after every change (the map's label cache follows it). */
    public int version;
    /** Average terrain colour under an entry's chunks, for picking colours (set by the window; may be null). */
    public Colours.Terrain terrain;

    /** Changed chunks per dimension id: chunk key -> new tags (only where they differ from the base). */
    private final Map<String, Map<Long, ChunkTags>> changes = new HashMap<>();
    private final Map<String, List<Long>> taggedCache = new HashMap<>();
    private final Map<String, List<Long>> partialCache = new HashMap<>();
    private final List<Runnable> listeners = new ArrayList<>();

    public WorldModel(WorldSave save, Map<String, DimensionIndex> indexes, Map<String, Map<Long, ChunkTags>> base,
                      RegionCatalog catalog, CreatureCatalog creatures) {
        this.save = save;
        this.indexes = indexes;
        this.base = new LinkedHashMap<>();
        base.forEach((d, m) -> this.base.put(d, new HashMap<>(m)));
        this.catalog = catalog;
        this.creatures = creatures;
        recount();
    }

    // ---- reading ----

    public ChunkTags tags(String dim, long key) {
        Map<Long, ChunkTags> c = changes.get(dim);
        if (c != null && c.containsKey(key)) return c.get(key);
        return baseTags(dim, key);
    }

    /** A chunk's tags in the region map as last read or saved. */
    public ChunkTags baseTags(String dim, long key) {
        Map<Long, ChunkTags> b = base.get(dim);
        ChunkTags t = b == null ? null : b.get(key);
        return t == null ? ChunkTags.EMPTY : t;
    }

    /** Every dimension that has chunks or tags: the world's dimensions, then any other one found in the region map. */
    public List<String> dimensions() {
        Set<String> out = new LinkedHashSet<>(indexes.keySet());
        out.addAll(base.keySet());
        out.addAll(changes.keySet());
        return new ArrayList<>(out);
    }

    public ChunkTags tags(String dim, int x, int z) {
        return tags(dim, DimensionIndex.key(x, z));
    }

    /**
     * Every chunk can be painted, also partly generated and never generated ones (claude/region-map-file.md,
     * decision 4: the tags live in the datapack, not in the chunk).
     */
    public boolean paintable(String dim, long key) {
        return true;
    }

    /** Keys of the chunks with any region data (after changes), for drawing. */
    public List<Long> tagged(String dim) {
        return taggedCache.computeIfAbsent(dim, d -> {
            Set<Long> keys = new LinkedHashSet<>();
            Map<Long, ChunkTags> b = base.get(d);
            if (b != null) for (Map.Entry<Long, ChunkTags> e : b.entrySet()) if (!e.getValue().isEmpty()) keys.add(e.getKey());
            Map<Long, ChunkTags> ch = changes.get(d);
            if (ch != null) for (Map.Entry<Long, ChunkTags> e : ch.entrySet()) {
                if (e.getValue().isEmpty()) keys.remove(e.getKey()); else keys.add(e.getKey());
            }
            return new ArrayList<>(keys);
        });
    }

    /** Keys of partly generated chunks (greyed out on the map, decision 29). */
    public List<Long> partial(String dim) {
        return partialCache.computeIfAbsent(dim, d -> {
            List<Long> keys = new ArrayList<>();
            DimensionIndex idx = indexes.get(d);
            if (idx != null) for (DimensionIndex.ChunkInfo c : idx.chunks.values()) if (!FULL.equals(c.status())) keys.add(DimensionIndex.key(c.x(), c.z()));
            return keys;
        });
    }

    /** Number of chunks whose region data differs from the world on disk. */
    public int pendingChunks() {
        int n = 0;
        for (Map<Long, ChunkTags> m : changes.values()) n += m.size();
        return n;
    }

    /**
     * The tool's datapack as last read or saved (path in the pack -> text), set by the window when the world opens and
     * after each save. When the datapack built from the current lists differs, there are unsaved creature/name changes.
     */
    public java.util.Map<String, String> datapackBaseline = java.util.Map.of();

    /** After a save: the saved tags become the base, nothing is pending. The undo history stays. */
    public void markSaved(java.util.Map<String, String> datapack) {
        for (Map.Entry<String, Map<Long, ChunkTags>> d : changes.entrySet()) {
            Map<Long, ChunkTags> b = base.computeIfAbsent(d.getKey(), k -> new HashMap<>());
            for (Map.Entry<Long, ChunkTags> c : d.getValue().entrySet()) {
                if (c.getValue().isEmpty()) b.remove(c.getKey()); else b.put(c.getKey(), c.getValue());
            }
        }
        changes.clear();
        taggedCache.clear();
        datapackBaseline = datapack;
        changed();
    }

    /** The pending chunk changes per dimension (for saving in step 3 and for checks). */
    public Map<String, Map<Long, ChunkTags>> pendingChanges() {
        return changes;
    }

    // ---- changing chunks ----

    /** Sets a chunk's tags (no history; commands call this). Keeps "changes" minimal: equal to base = no change. */
    public void setTags(String dim, long key, ChunkTags tags) {
        Map<Long, ChunkTags> m = changes.computeIfAbsent(dim, d -> new HashMap<>());
        if (sameTags(baseTags(dim, key), tags)) m.remove(key); else m.put(key, tags);
        taggedCache.remove(dim);
    }

    static boolean sameTags(ChunkTags a, ChunkTags b) {
        return java.util.Objects.equals(a.region(), b.region()) && new LinkedHashSet<>(a.subregions()).equals(new LinkedHashSet<>(b.subregions()));
    }

    /** A set of chunk changes as one undoable step. */
    public final class ChunkCommand implements History.Command {
        final String dim;
        final Map<Long, ChunkTags> before = new LinkedHashMap<>();
        final Map<Long, ChunkTags> after = new LinkedHashMap<>();
        /** The entry painted (not erased) by this stroke: checked for colour clashes when the stroke ends. */
        public RegionCatalog.Entry painted;
        /** Colour / pattern changes the stroke caused (step 4 part 2), undone with it. */
        List<Colours.Change> colourChanges = List.of();

        public ChunkCommand(String dim) {
            this.dim = dim;
        }

        public List<Colours.Change> colourChanges() {
            return colourChanges;
        }

        /** Applies a change now and records it (the first "before" of a chunk is kept). */
        public void change(long key, ChunkTags now) {
            ChunkTags old = tags(dim, key);
            if (sameTags(old, now)) return;
            before.putIfAbsent(key, old);
            after.put(key, now);
            setTags(dim, key, now);
        }

        public boolean isEmpty() {
            return after.isEmpty();
        }

        @Override
        public void undo() {
            for (Colours.Change c : colourChanges) Colours.apply(catalog, c, false);
            before.forEach((k, t) -> setTags(dim, k, t));
        }

        @Override
        public void redo() {
            after.forEach((k, t) -> setTags(dim, k, t));
            for (Colours.Change c : colourChanges) Colours.apply(catalog, c, true);
        }
    }

    /** The tags a chunk gets from one brush touch: region brush sets (or erases) the region, subregion brush adds (or removes) it. */
    public static ChunkTags brushed(ChunkTags t, Entry brush, boolean erase) {
        if (brush.kind == Kind.REGION) {
            if (erase) return brush.id.equals(t.region()) ? new ChunkTags(null, t.subregions()) : t;
            return new ChunkTags(brush.id, t.subregions());
        }
        List<String> subs = new ArrayList<>(t.subregions());
        if (erase) subs.remove(brush.id);
        else if (!subs.contains(brush.id)) subs.add(brush.id);
        return new ChunkTags(t.region(), subs);
    }

    // ---- changing regions ----

    /** Creates a region/subregion (undoable). */
    public void create(Entry e) {
        Entry snapshot = e.copy();
        History.Command c = new History.Command() {
            @Override
            public void undo() {
                Entry cur = catalog.get(snapshot.kind, snapshot.id);
                if (cur != null) catalog.remove(cur);
            }

            @Override
            public void redo() {
                catalog.add(snapshot.copy());
            }
        };
        c.redo();
        history.push(c);
        changed();
    }

    /** Applies edits to an entry: name, group, creature rows, and the id (only while unused). Undoable. */
    public void edit(Entry entry, Entry edited) {
        Entry before = entry.copy();
        Entry after = edited.copy();
        History.Command c = new History.Command() {
            @Override
            public void undo() {
                apply(after.id, before);
            }

            @Override
            public void redo() {
                apply(before.id, after);
            }

            private void apply(String currentId, Entry to) {
                Entry cur = catalog.get(to.kind, currentId);
                if (cur == null) return;
                if (!cur.id.equals(to.id)) catalog.changeId(cur, to.id);
                cur.setFrom(to);
            }
        };
        c.redo();
        history.push(c);
        changed();
    }

    /**
     * Changes the type of an unused entry (region <-> subregion): removes it and adds it with the other kind. Undoable.
     */
    public void changeKind(Entry entry, Entry editedOtherKind) {
        Entry before = entry.copy();
        Entry after = editedOtherKind.copy();
        History.Command c = new History.Command() {
            @Override
            public void undo() {
                Entry cur = catalog.get(after.kind, after.id);
                if (cur != null) catalog.remove(cur);
                catalog.add(before.copy());
            }

            @Override
            public void redo() {
                Entry cur = catalog.get(before.kind, before.id);
                if (cur != null) catalog.remove(cur);
                catalog.add(after.copy());
            }
        };
        c.redo();
        history.push(c);
        changed();
    }

    /** Deletes an entry and removes it from every chunk that uses it, in every dimension (one undoable step). */
    public void delete(Entry entry) {
        Entry snapshot = entry.copy();
        List<ChunkCommand> chunkCommands = new ArrayList<>();
        for (String dim : dimensions()) {
            ChunkCommand cc = new ChunkCommand(dim);
            for (long key : new ArrayList<>(tagged(dim))) {
                ChunkTags t = tags(dim, key);
                if (entry.kind == Kind.REGION && entry.id.equals(t.region())) cc.change(key, new ChunkTags(null, t.subregions()));
                if (entry.kind == Kind.SUBREGION && t.subregions().contains(entry.id)) cc.change(key, brushed(t, entry, true));
            }
            if (!cc.isEmpty()) chunkCommands.add(cc);
        }
        Entry cur = catalog.get(snapshot.kind, snapshot.id);
        if (cur != null) catalog.remove(cur);
        History.Command c = new History.Command() {
            @Override
            public void undo() {
                catalog.add(snapshot.copy());
                for (ChunkCommand cc : chunkCommands) cc.undo();
            }

            @Override
            public void redo() {
                for (ChunkCommand cc : chunkCommands) cc.redo();
                Entry e = catalog.get(snapshot.kind, snapshot.id);
                if (e != null) catalog.remove(e);
            }
        };
        history.push(c);
        changed();
    }

    /** Records any other finished command (e.g. a selection change) as one step. */
    public void pushCommand(History.Command c) {
        history.push(c);
        changed();
    }

    /** Records a finished chunk command (brush stroke) as one step. */
    public void push(ChunkCommand c) {
        if (c.isEmpty()) return;
        taggedCache.clear();
        if (c.painted != null) c.colourChanges = Colours.fixAfterPaint(this, c.painted, terrain);
        history.push(c);
        changed();
    }

    public void undo() {
        history.undo();
        changed();
    }

    public void redo() {
        history.redo();
        changed();
    }

    // ---- bookkeeping ----

    public void addListener(Runnable r) {
        listeners.add(r);
    }

    /** After any change: recount, save the library, tell the UI. */
    public void changed() {
        version++;
        taggedCache.clear();
        recount();
        catalog.save();
        for (Runnable r : listeners) r.run();
    }

    /** Recounts the chunks using each region and subregion (all dimensions, changes included). */
    public void recount() {
        Map<String, Integer> r = new HashMap<>(), s = new HashMap<>();
        for (String dim : dimensions()) {
            for (long key : tagged(dim)) {
                ChunkTags t = tags(dim, key);
                if (t.region() != null) r.merge(t.region(), 1, Integer::sum);
                for (String sub : t.subregions()) s.merge(sub, 1, Integer::sum);
            }
        }
        for (Entry e : catalog.entries(Kind.REGION)) e.chunkCount = r.getOrDefault(e.id, 0);
        for (Entry e : catalog.entries(Kind.SUBREGION)) e.chunkCount = s.getOrDefault(e.id, 0);
    }

    /** Chunks per id of one kind in one dimension (changes included): the lists' "otra dim." tag. */
    public Map<String, Integer> countsIn(String dim, Kind kind) {
        Map<String, Integer> out = new HashMap<>();
        if (dim == null) return out;
        for (long key : tagged(dim)) {
            ChunkTags t = tags(dim, key);
            if (kind == Kind.REGION) {
                if (t.region() != null) out.merge(t.region(), 1, Integer::sum);
            } else {
                for (String sub : t.subregions()) out.merge(sub, 1, Integer::sum);
            }
        }
        return out;
    }

    /** Where an entry is painted: dimension id -> chunks (only dimensions where it's used), in the save's order. */
    public Map<String, Integer> usage(Kind kind, String id) {
        Map<String, Integer> out = new LinkedHashMap<>();
        for (String dim : dimensions()) {
            int n = countsIn(dim, kind).getOrDefault(id, 0);
            if (n > 0) out.put(dim, n);
        }
        return out;
    }

    /** Ids painted in a region map (for building the catalog before a model exists). */
    public static Map<Kind, Set<String>> worldIds(Collection<Map<Long, ChunkTags>> dims) {
        Map<Kind, Set<String>> out = new HashMap<>();
        out.put(Kind.REGION, new java.util.TreeSet<>());
        out.put(Kind.SUBREGION, new java.util.TreeSet<>());
        for (Map<Long, ChunkTags> d : dims) {
            for (ChunkTags t : d.values()) {
                if (t.region() != null) out.get(Kind.REGION).add(t.region());
                out.get(Kind.SUBREGION).addAll(t.subregions());
            }
        }
        return out;
    }

    /** Chunk counts per id in a region map. */
    public static Map<Kind, Map<String, Integer>> worldCounts(Collection<Map<Long, ChunkTags>> dims) {
        Map<String, Integer> r = new HashMap<>(), s = new HashMap<>();
        for (Map<Long, ChunkTags> d : dims) {
            for (ChunkTags t : d.values()) {
                if (t.region() != null) r.merge(t.region(), 1, Integer::sum);
                for (String sub : t.subregions()) s.merge(sub, 1, Integer::sum);
            }
        }
        return Map.of(Kind.REGION, r, Kind.SUBREGION, s);
    }

    /**
     * Region data stored in the chunks themselves (worlds tagged before 2026-12-18, e.g. with the old /tvcregion set):
     * dimension id -> chunk key -> tags. Only read when the world has no region map yet; then it's imported as unsaved
     * changes and written into tvc-regions.zip on the next save.
     */
    public static Map<String, Map<Long, ChunkTags>> chunkTags(Map<String, DimensionIndex> indexes) {
        Map<String, Map<Long, ChunkTags>> out = new LinkedHashMap<>();
        for (Map.Entry<String, DimensionIndex> d : indexes.entrySet()) {
            for (DimensionIndex.ChunkInfo c : d.getValue().chunks.values()) {
                if (!c.tags().isEmpty()) out.computeIfAbsent(d.getKey(), k -> new HashMap<>()).put(DimensionIndex.key(c.x(), c.z()), c.tags());
            }
        }
        return out;
    }

    /** Imports tags as unsaved changes (no undo step). Returns the number of chunks that changed. */
    public int importChanges(Map<String, Map<Long, ChunkTags>> tags) {
        int n = 0;
        for (Map.Entry<String, Map<Long, ChunkTags>> d : tags.entrySet()) {
            for (Map.Entry<Long, ChunkTags> c : d.getValue().entrySet()) {
                if (!sameTags(tags(d.getKey(), c.getKey()), c.getValue())) {
                    setTags(d.getKey(), c.getKey(), c.getValue());
                    n++;
                }
            }
        }
        if (n > 0) {
            taggedCache.clear();
            recount();
        }
        return n;
    }
}
