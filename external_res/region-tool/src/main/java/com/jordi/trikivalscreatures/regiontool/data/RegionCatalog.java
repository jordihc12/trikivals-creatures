package com.jordi.trikivalscreatures.regiontool.data;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * The regions and subregions shown in the left bar, with what the tool keeps for each: name, group, creature rows,
 * eye state. Built from the tool library merged with the opened world (design decisions 19 and 26): every region
 * found in the world (its chunks, its datapack, the regions the game loaded) is listed, and for those the world's
 * names and creature rows win; groups, eyes, fold states and regions not painted anywhere come from the library.
 * <p>
 * The library is {@code library.json} in the tool's data folder ({@link Settings#dataFolder()}), saved after every change.
 */
public final class RegionCatalog {

    public enum Kind {
        REGION("regions"), SUBREGION("subregions");

        public final String jsonKey;

        Kind(String jsonKey) {
            this.jsonKey = jsonKey;
        }
    }

    /** One region or subregion. {@code group} null = "Ungrouped". {@code chunkCount}: chunks using it, all dimensions. */
    public static final class Entry {
        public final Kind kind;
        public String id;
        public String name;
        public String group;
        public boolean visible = true;
        /** -1 = not given yet (gets the first free palette colour). */
        public int colour = -1;
        /** Sub-regions only: hatching pattern 0 = diagonal, 1 = cross, 2 = dots, 3 = vertical; -1 = not given yet. */
        public int pattern = -1;
        public int chunkCount;
        public List<SpawnRow> spawns = new ArrayList<>();

        public Entry(Kind kind, String id) {
            this.kind = kind;
            this.id = id;
            this.name = id;
        }

        /** A detached copy (for undo and for the pop-up). */
        public Entry copy() {
            Entry e = new Entry(kind, id);
            e.name = name;
            e.group = group;
            e.visible = visible;
            e.colour = colour;
            e.pattern = pattern;
            e.chunkCount = chunkCount;
            e.spawns = new ArrayList<>(spawns);
            return e;
        }

        /** Copies the user-editable fields from {@code o} (name, group, spawns; not id, kind, counts). */
        public void setFrom(Entry o) {
            name = o.name;
            group = o.group;
            spawns = new ArrayList<>(o.spawns);
        }
    }

    /**
     * Fixed palettes. They stay away from map colours: no greens (grass, leaves), sand yellows, water blues or dirt
     * browns, and (step 4, Jordi 2026-12-14) **no greys, white or black**: those are the filter's colours, so a grey
     * region looked the same filtered or not. Regions are fills, sub-regions hatching, so the palettes can overlap.
     */
    public static final int[] REGION_PALETTE = {0xFF2D95, 0xA040FF, 0xFF3B30, 0x00E5FF, 0xFF8A00, 0x6A5CFF,
            0xFF7AD9, 0xD500F9, 0xFF5E7E, 0x7C4DFF, 0xFFB3E6, 0xE040FB};
    public static final int[] SUBREGION_PALETTE = {0xFF00E5, 0x00F0FF, 0xFF4D4D, 0xFF9F1C, 0xB388FF, 0xFF8FC7,
            0x7C4DFF, 0xFF1744, 0xEA80FC, 0xFF6E40, 0xF50057, 0x40C4FF};
    /** Number of sub-region hatching patterns (diagonal, cross, dots, vertical). */
    public static final int PATTERNS = 4;

    public static int[] palette(Kind k) {
        return k == Kind.REGION ? REGION_PALETTE : SUBREGION_PALETTE;
    }

    private final Map<String, Entry> regions = new LinkedHashMap<>();
    private final Map<String, Entry> subregions = new LinkedHashMap<>();
    private final Map<Kind, Set<String>> folded = Map.of(Kind.REGION, new HashSet<>(), Kind.SUBREGION, new HashSet<>());
    private Path libraryFile;

    private Map<String, Entry> map(Kind k) {
        return k == Kind.REGION ? regions : subregions;
    }

    public Entry get(Kind kind, String id) {
        return id == null ? null : map(kind).get(id);
    }

    public List<Entry> entries(Kind kind) {
        return new ArrayList<>(map(kind).values());
    }

    /** True if any region or subregion (either kind) has this id: ids are unique across both (mod rule). */
    public boolean idTaken(String id, Entry except) {
        for (Kind k : Kind.values()) {
            Entry e = map(k).get(id);
            if (e != null && e != except) return true;
        }
        return false;
    }

    /** True if another entry of the same kind has this name (case and spaces ignored). */
    public boolean nameTaken(Kind kind, String name, Entry except) {
        String n = name.trim().toLowerCase();
        for (Entry e : map(kind).values()) if (e != except && e.name.trim().toLowerCase().equals(n)) return true;
        return false;
    }

    /** All group names in use (both kinds), sorted. */
    public List<String> groups() {
        TreeMap<String, String> g = new TreeMap<>(String.CASE_INSENSITIVE_ORDER);
        for (Kind k : Kind.values()) for (Entry e : map(k).values()) if (e.group != null && !e.group.isBlank()) g.put(e.group, e.group);
        return new ArrayList<>(g.values());
    }

    public void add(Entry e) {
        map(e.kind).put(e.id, e);
        recolour();
    }

    public void remove(Entry e) {
        map(e.kind).remove(e.id);
        recolour();
    }

    /** Changes an entry's id (only allowed while no chunk uses it; the caller checks). */
    public void changeId(Entry e, String newId) {
        Map<String, Entry> m = map(e.kind);
        m.remove(e.id);
        e.id = newId;
        m.put(newId, e);
        recolour();
    }

    public boolean isFolded(Kind kind, String group) {
        return folded.get(kind).contains(group == null ? "" : group);
    }

    public void setFolded(Kind kind, String group, boolean value) {
        if (value) folded.get(kind).add(group == null ? "" : group);
        else folded.get(kind).remove(group == null ? "" : group);
        save();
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

    /**
     * Gives a colour to every entry that has none: the first palette colour no other entry of its kind uses (then
     * the least used one). Colours never change once given, so a new region doesn't repaint the others (step 4 adds
     * neighbour- and terrain-aware choice). Remembered in the library.
     */
    public void recolour() {
        for (Kind k : Kind.values()) {
            int[] palette = palette(k);
            List<String> ids = new ArrayList<>(map(k).keySet());
            ids.sort(null);
            for (String id : ids) {
                Entry e = map(k).get(id);
                // a colour that's no longer in the palette (the old greys, white, black) is given again
                if (e.colour >= 0 && java.util.Arrays.stream(palette).noneMatch(c -> c == e.colour)) e.colour = -1;
                if (k == Kind.SUBREGION && e.pattern < 0) {
                    int[] uses = new int[PATTERNS];
                    for (Entry o : map(k).values()) if (o.pattern >= 0 && o.pattern < PATTERNS) uses[o.pattern]++;
                    int best = 0;
                    for (int p = 1; p < PATTERNS; p++) if (uses[p] < uses[best]) best = p;
                    e.pattern = best;
                }
                if (e.colour >= 0) continue;
                int best = palette[0], bestUses = Integer.MAX_VALUE;
                for (int c : palette) {
                    int uses = 0;
                    for (Entry o : map(k).values()) if (o.colour == c) uses++;
                    if (uses < bestUses) {
                        best = c;
                        bestUses = uses;
                    }
                }
                e.colour = best;
            }
        }
    }

    /**
     * Builds the catalog: library first, then the world on top.
     *
     * @param worldIds   region and subregion ids painted in the world's chunks (all dimensions)
     * @param counts     chunk counts per id (regions, subregions)
     * @param library    the library file (missing = empty); null for no library (tests)
     */
    public static RegionCatalog build(Map<Kind, Set<String>> worldIds, Map<Kind, Map<String, Integer>> counts,
                                      DatapackRegions datapackNames, DatapackSpawns datapackSpawns,
                                      CreatureCatalog creatures, Path library) {
        RegionCatalog c = new RegionCatalog();
        c.libraryFile = library;
        if (library != null) c.loadLibrary();
        for (Kind k : Kind.values()) {
            Map<String, String> dpNames = k == Kind.REGION ? datapackNames.regionNames : datapackNames.subregionNames;
            Map<String, String> modNames = k == Kind.REGION ? creatures.regionNames : creatures.subregionNames;
            Map<String, List<SpawnRow>> dpSpawns = k == Kind.REGION ? datapackSpawns.byRegion : datapackSpawns.bySubregion;
            Set<String> ids = new java.util.TreeSet<>(worldIds.getOrDefault(k, Set.of()));
            ids.addAll(dpNames.keySet());
            ids.addAll(modNames.keySet());
            ids.addAll(dpSpawns.keySet());
            for (String id : ids) {
                Entry e = c.map(k).computeIfAbsent(id, x -> new Entry(k, x));
                String name = dpNames.containsKey(id) ? dpNames.get(id) : modNames.get(id);
                if (name != null) e.name = name;
                if (dpSpawns.containsKey(id)) e.spawns = new ArrayList<>(dpSpawns.get(id));
            }
            for (Entry e : c.map(k).values()) e.chunkCount = counts.getOrDefault(k, Map.of()).getOrDefault(e.id, 0);
        }
        c.recolour();
        return c;
    }

    private void loadLibrary() {
        try {
            if (!Files.isRegularFile(libraryFile)) return;
            Map<String, Object> root = Json.obj(Json.parse(Files.readString(libraryFile, StandardCharsets.UTF_8)));
            if (root == null) return;
            for (Kind k : Kind.values()) {
                List<Object> list = Json.arr(root.get(k.jsonKey));
                if (list != null) {
                    for (Object o : list) {
                        Map<String, Object> m = Json.obj(o);
                        if (m == null || Json.str(m.get("id")) == null) continue;
                        Entry e = new Entry(k, Json.str(m.get("id")));
                        if (Json.str(m.get("name")) != null) e.name = Json.str(m.get("name"));
                        e.group = Json.str(m.get("group"));
                        e.visible = !Boolean.FALSE.equals(m.get("visible"));
                        if (Json.str(m.get("colour")) != null && Json.str(m.get("colour")).matches("#[0-9A-Fa-f]{6}")) {
                            e.colour = Integer.parseInt(Json.str(m.get("colour")).substring(1), 16);
                        }
                        if (m.get("pattern") instanceof Number pn && pn.intValue() >= 0 && pn.intValue() < PATTERNS) e.pattern = pn.intValue();
                        List<Object> spawns = Json.arr(m.get("spawns"));
                        if (spawns != null) {
                            for (Object s : spawns) {
                                SpawnRow r = SpawnRow.fromJson(Json.obj(s), null);
                                if (r != null) e.spawns.add(r);
                            }
                        }
                        map(k).put(e.id, e);
                    }
                }
                Map<String, Object> f = Json.obj(root.get("folded"));
                List<Object> fl = f == null ? null : Json.arr(f.get(k.jsonKey));
                if (fl != null) for (Object o : fl) if (o instanceof String s) folded.get(k).add(s);
            }
        } catch (IOException | RuntimeException e) {
            System.err.println("Couldn't read the library " + libraryFile + ": " + e.getMessage());
        }
    }

    /** Writes the library (no-op without a library file). */
    public void save() {
        if (libraryFile == null) return;
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("format", 1L);
        Map<String, Object> f = new LinkedHashMap<>();
        for (Kind k : Kind.values()) {
            List<Object> list = new ArrayList<>();
            for (Entry e : map(k).values()) {
                Map<String, Object> m = new LinkedHashMap<>();
                m.put("id", e.id);
                m.put("name", e.name);
                if (e.group != null && !e.group.isBlank()) m.put("group", e.group);
                if (!e.visible) m.put("visible", false);
                if (e.colour >= 0) m.put("colour", String.format("#%06X", e.colour));
                if (e.kind == Kind.SUBREGION && e.pattern >= 0) m.put("pattern", (long) e.pattern);
                if (!e.spawns.isEmpty()) {
                    List<Object> rows = new ArrayList<>();
                    for (SpawnRow r : e.spawns) rows.add(r.toJson());
                    m.put("spawns", rows);
                }
                list.add(m);
            }
            root.put(k.jsonKey, list);
            List<Object> fl = new ArrayList<>(new java.util.TreeSet<>(folded.get(k)));
            f.put(k.jsonKey, fl);
        }
        root.put("folded", f);
        try {
            Files.createDirectories(libraryFile.getParent());
            Path tmp = libraryFile.resolveSibling(libraryFile.getFileName() + ".tmp");
            Files.writeString(tmp, Json.write(root), StandardCharsets.UTF_8);
            Files.move(tmp, libraryFile, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
        } catch (IOException e) {
            System.err.println("Couldn't save the library: " + e.getMessage());
        }
    }
}
