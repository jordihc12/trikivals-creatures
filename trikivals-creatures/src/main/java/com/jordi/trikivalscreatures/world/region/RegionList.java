package com.jordi.trikivalscreatures.world.region;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * The known regions and subregions ({@code data/trikivals-creatures/regions/regions.json}), shared by the mod and
 * the Region Tool. Ids are lowercase and unique; names (with accents) are only for display. (No colours: the tool
 * picks them itself, claude/region-tool.md decision 21.)
 */
public record RegionList(Map<String, Info> regions, Map<String, Info> subregions) {

    public static final RegionList EMPTY = new RegionList(Map.of(), Map.of());

    public record Info(String id, String name) {}

    public RegionList {
        regions = Collections.unmodifiableMap(new LinkedHashMap<>(regions));
        subregions = Collections.unmodifiableMap(new LinkedHashMap<>(subregions));
    }

    public boolean hasRegion(String id) {
        return this.regions.containsKey(id);
    }

    public boolean hasSubregion(String id) {
        return this.subregions.containsKey(id);
    }

    /** Display name of a region, or the id itself when it isn't in the list. */
    public String regionName(String id) {
        Info info = this.regions.get(id);
        return info == null ? id : info.name();
    }

    /** Display name of a subregion, or the id itself when it isn't in the list. */
    public String subregionName(String id) {
        Info info = this.subregions.get(id);
        return info == null ? id : info.name();
    }
}
