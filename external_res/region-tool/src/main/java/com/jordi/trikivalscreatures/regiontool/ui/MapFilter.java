package com.jordi.trikivalscreatures.regiontool.ui;

import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Entry;
import com.jordi.trikivalscreatures.regiontool.data.RegionCatalog.Kind;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Objects;
import java.util.Set;

/**
 * The map filter (step 4, multi-filter, Jordi 2026-12-14): any mix of regions, sub-regions and groups. A chunk is in
 * the filter when it has ANY of the filtered entries. Groups are kept as groups, so the filter is live: an entry added
 * to the group later (or moved out of it) follows. Entries are kept by kind + id, so undo / redo can't leave stale
 * objects. {@code group null} = "Sin Grupo".
 */
public final class MapFilter {

    /** One thing in the filter: an entry (kind + id) or a group (kind + group name). */
    public record Key(boolean group, Kind kind, String id) {
    }

    /** How much of a group is in the filter (for its check mark). */
    public enum State { NONE, SOME, ALL }

    private final Set<Key> keys = new LinkedHashSet<>();
    /**
     * Creature mode (step 4 part 2, Jordi 11:31: two modes in the filter): one creature id, or null = region mode.
     * The region choices are kept while a creature is shown and come back when a region row is picked again.
     */
    private String creature;
    private String creatureName;

    /** Nothing filtered at all (no regions and no creature). */
    public boolean isEmpty() {
        return keys.isEmpty() && creature == null;
    }

    /** Region mode with nothing ticked. */
    public boolean regionsEmpty() {
        return keys.isEmpty();
    }

    /** Clears everything (Shift+F, "Sin filtro"). */
    public void clear() {
        keys.clear();
        creature = null;
        creatureName = null;
    }

    public String creature() {
        return creature;
    }

    /** Shows a creature (creature mode), or null to go back to the regions. */
    public void setCreature(String id, String name) {
        creature = id;
        creatureName = name;
    }

    public List<Key> keys() {
        return new ArrayList<>(keys);
    }

    /** Only this entry (right click > Filtrar por Esta... kept for the old single behaviour; used by checks). */
    public void set(Entry e) {
        keys.clear();
        if (e != null) keys.add(entryKey(e));
    }

    // ---- reading (always against the current catalog: live groups) ----

    /** Every entry in the filter now (groups expanded), in catalog order. */
    public List<Entry> entries(RegionCatalog cat) {
        List<Entry> out = new ArrayList<>();
        if (cat == null || creature != null) return out;
        for (Kind k : Kind.values()) for (Entry e : cat.entries(k)) if (contains(cat, e)) out.add(e);
        return out;
    }

    /** The ids of one kind in the filter now. */
    public Set<String> ids(RegionCatalog cat, Kind kind) {
        Set<String> out = new LinkedHashSet<>();
        for (Entry e : entries(cat)) if (e.kind == kind) out.add(e.id);
        return out;
    }

    public boolean contains(RegionCatalog cat, Entry e) {
        if (e == null || creature != null) return false;
        if (keys.contains(entryKey(e))) return true;
        for (Key k : keys) if (k.group() && k.kind() == e.kind && sameGroup(k.id(), e.group)) return true;
        return false;
    }

    /** True when the group itself is in the filter (funnel on the group header). */
    public boolean hasGroup(Kind kind, String group) {
        return creature == null && keys.contains(groupKey(kind, group));
    }

    public State groupState(RegionCatalog cat, Kind kind, String group) {
        List<Entry> members = members(cat, kind, group);
        if (hasGroup(kind, group)) return State.ALL;
        int in = 0;
        for (Entry e : members) if (contains(cat, e)) in++;
        return members.isEmpty() || in == 0 ? State.NONE : in == members.size() ? State.ALL : State.SOME;
    }

    // ---- changing ----

    /**
     * Clicking an entry: adds it, or removes it when it's in. An entry that's in because of its group is taken out by
     * replacing the group with its other members (that group then stops being live).
     */
    public void toggle(RegionCatalog cat, Entry e) {
        creature = null; // a region row brings back region mode
        if (keys.remove(entryKey(e))) {
            if (!contains(cat, e)) return;
        } else if (!contains(cat, e)) {
            keys.add(entryKey(e));
            return;
        }
        Key g = groupKey(e.kind, e.group);
        if (keys.remove(g)) {
            for (Entry m : members(cat, e.kind, e.group)) if (m != e) keys.add(entryKey(m));
        }
    }

    /** Clicking a group: adds the group (live); when the whole group is already in, removes it and its members. */
    public void toggleGroup(RegionCatalog cat, Kind kind, String group) {
        creature = null;
        boolean all = groupState(cat, kind, group) == State.ALL && !members(cat, kind, group).isEmpty() || hasGroup(kind, group);
        for (Entry m : members(cat, kind, group)) keys.remove(entryKey(m));
        if (all) keys.remove(groupKey(kind, group));
        else keys.add(groupKey(kind, group));
    }

    /** Drops entries that no longer exist (deleted, undo of a create). Groups stay: they are live. */
    public void retain(RegionCatalog cat) {
        keys.removeIf(k -> !k.group() && (cat == null || cat.get(k.kind(), k.id()) == null));
    }

    /** After an id change (edit of an unused entry): the filter follows it. */
    public void renameId(Kind kind, String oldId, String newId) {
        if (keys.remove(new Key(false, kind, oldId))) keys.add(new Key(false, kind, newId));
    }

    // ---- text (top-bar button and status bar) ----

    /**
     * One entry: its name; one group: its name (with "(Regi\u00f3n)" / "(Sub-Regi\u00f3n)" when the other list has a group with
     * that name too); only groups: "X grupos"; anything else: the entries counted ("2 regiones, 1 sub-region").
     */
    public String text(RegionCatalog cat) {
        if (creature != null) return creatureName != null ? creatureName : creature;
        if (keys.isEmpty()) return Texts.t("filter.none");
        if (keys.size() == 1) {
            Key k = keys.iterator().next();
            if (!k.group()) {
                Entry e = cat == null ? null : cat.get(k.kind(), k.id());
                return e == null ? k.id() : e.name;
            }
            return groupLabel(cat, k.kind(), k.id(), true);
        }
        boolean onlyGroups = keys.stream().allMatch(Key::group);
        if (onlyGroups) return Texts.t("filter.count.groups", keys.size());
        int r = 0, s = 0;
        for (Entry e : entries(cat)) if (e.kind == Kind.REGION) r++; else s++;
        String regions = Texts.t(r == 1 ? "filter.count.region" : "filter.count.regions", r);
        String subs = Texts.t(s == 1 ? "filter.count.subregion" : "filter.count.subregions", s);
        if (s == 0) return regions;
        if (r == 0) return subs;
        return regions + ", " + subs;
    }

    /** "Islas", or "Islas (Regi\u00f3n)" when {@code qualify} and the other list has an "Islas" group too. */
    public static String groupLabel(RegionCatalog cat, Kind kind, String group, boolean qualify) {
        String name = group == null ? Texts.t("list.ungrouped") : group;
        if (cat != null && group != null) {
            // the group's name as the list shows it (keys keep it in lower case)
            for (String g : cat.grouped(kind).keySet()) if (g != null && sameGroup(g, group)) name = g;
        }
        if (!qualify || cat == null) return name;
        Kind other = kind == Kind.REGION ? Kind.SUBREGION : Kind.REGION;
        boolean both = cat.grouped(other).entrySet().stream().anyMatch(en -> sameGroup(en.getKey(), group)
                && (en.getKey() != null || !en.getValue().isEmpty()));
        if (!both) return name;
        return name + " (" + Texts.t(kind == Kind.REGION ? "filter.kind.region" : "filter.kind.subregion") + ")";
    }

    // ---- helpers ----

    public static List<Entry> members(RegionCatalog cat, Kind kind, String group) {
        List<Entry> out = new ArrayList<>();
        if (cat == null) return out;
        for (Entry e : cat.entries(kind)) if (sameGroup(group, e.group)) out.add(e);
        return out;
    }

    static boolean sameGroup(String a, String b) {
        String x = a == null || a.isBlank() ? null : a.trim(), y = b == null || b.isBlank() ? null : b.trim();
        return x == null ? y == null : y != null && x.equalsIgnoreCase(y);
    }

    private static Key entryKey(Entry e) {
        return new Key(false, e.kind, e.id);
    }

    private static Key groupKey(Kind kind, String group) {
        return new Key(true, kind, group == null || group.isBlank() ? null : group.trim().toLowerCase(java.util.Locale.ROOT));
    }

    @Override
    public boolean equals(Object o) {
        return o instanceof MapFilter f && f.keys.equals(keys);
    }

    @Override
    public int hashCode() {
        return Objects.hash(keys);
    }
}
