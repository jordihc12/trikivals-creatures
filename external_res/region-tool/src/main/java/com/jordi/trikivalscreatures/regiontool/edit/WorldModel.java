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
 * The opened world plus the changes made in the tool (design: step 2). The chunks' region data as scanned
 * ({@link DimensionIndex}) is the base; changes are kept here in memory per dimension until they are saved
 * (step 3). Also owns the region catalog and the undo history, and recounts chunks per region after each change.
 */
public final class WorldModel {

    public static final String FULL = "minecraft:full";

    public final WorldSave save;
    public final Map<String, DimensionIndex> indexes;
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

    public WorldModel(WorldSave save, Map<String, DimensionIndex> indexes, RegionCatalog catalog, CreatureCatalog creatures) {
        this.save = save;
        this.indexes = indexes;
        this.catalog = catalog;
        this.creatures = creatures;
        recount();
    }

    // ---- reading ----

    public ChunkTags tags(String dim, long key) {
        Map<Long, ChunkTags> c = changes.get(dim);
        if (c != null && c.containsKey(key)) return c.get(key);
        DimensionIndex idx = indexes.get(dim);
        DimensionIndex.ChunkInfo info = idx == null ? null : idx.chunks.get(key);
        return info == null ? ChunkTags.EMPTY : info.tags();
    }

    public ChunkTags tags(String dim, int x, int z) {
        return tags(dim, DimensionIndex.key(x, z));
    }

    /** Only fully generated chunks can be painted (decision 29). */
    public boolean paintable(String dim, long key) {
        DimensionIndex idx = indexes.get(dim);
        DimensionIndex.ChunkInfo info = idx == null ? null : idx.chunks.get(key);
        return info != null && FULL.equals(info.status());
    }

    /** Keys of the chunks with any region data (after changes), for drawing. */
    public List<Long> tagged(String dim) {
        return taggedCache.computeIfAbsent(dim, d -> {
            Set<Long> keys = new LinkedHashSet<>();
            DimensionIndex idx = indexes.get(d);
            if (idx != null) for (DimensionIndex.ChunkInfo c : idx.chunks.values()) if (!c.tags().isEmpty()) keys.add(DimensionIndex.key(c.x(), c.z()));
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
            DimensionIndex idx = indexes.get(d.getKey());
            if (idx == null) continue;
            for (Map.Entry<Long, ChunkTags> c : d.getValue().entrySet()) {
                DimensionIndex.ChunkInfo i = idx.chunks.get(c.getKey());
                if (i != null) idx.chunks.put(c.getKey(), new DimensionIndex.ChunkInfo(i.x(), i.z(), i.dataX(), i.dataZ(), i.status(),
                        c.getValue(), i.inhabitedTime(), i.lastUpdate(), i.dataVersion()));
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
        DimensionIndex idx = indexes.get(dim);
        DimensionIndex.ChunkInfo info = idx == null ? null : idx.chunks.get(key);
        ChunkTags base = info == null ? ChunkTags.EMPTY : info.tags();
        Map<Long, ChunkTags> m = changes.computeIfAbsent(dim, d -> new HashMap<>());
        if (sameTags(base, tags)) m.remove(key); else m.put(key, tags);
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
        for (String dim : indexes.keySet()) {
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
        for (String dim : indexes.keySet()) {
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
        for (String dim : indexes.keySet()) {
            int n = countsIn(dim, kind).getOrDefault(id, 0);
            if (n > 0) out.put(dim, n);
        }
        return out;
    }

    /** Ids painted in the base world (for building the catalog before a model exists). */
    public static Map<Kind, Set<String>> worldIds(Collection<DimensionIndex> dims) {
        Map<Kind, Set<String>> out = new HashMap<>();
        out.put(Kind.REGION, new java.util.TreeSet<>());
        out.put(Kind.SUBREGION, new java.util.TreeSet<>());
        for (DimensionIndex d : dims) {
            for (DimensionIndex.ChunkInfo c : d.chunks.values()) {
                if (c.tags().region() != null) out.get(Kind.REGION).add(c.tags().region());
                out.get(Kind.SUBREGION).addAll(c.tags().subregions());
            }
        }
        return out;
    }

    /** Chunk counts per id in the base world. */
    public static Map<Kind, Map<String, Integer>> worldCounts(Collection<DimensionIndex> dims) {
        Map<String, Integer> r = new HashMap<>(), s = new HashMap<>();
        for (DimensionIndex d : dims) d.countUsage(r, s);
        return Map.of(Kind.REGION, r, Kind.SUBREGION, s);
    }
}
